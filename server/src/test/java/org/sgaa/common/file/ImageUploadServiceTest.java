package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.common.BizException;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.UploadFileMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosClientException;
import com.qcloud.cos.model.ObjectMetadata;

class ImageUploadServiceTest {

    @TempDir Path root;
    private JdbcTemplate jdbc;
    private UploadFileMapper files;
    private TransactionTemplate transactions;
    private LocalFileStorage local;
    private MockMultipartFile picture;

    @BeforeEach
    void setup() throws Exception {
        var db = new JdbcDataSource();
        db.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(db);
        // 使用真实 upload_file 建表语句，仅去掉 H2 不支持的 MySQL 排序规则与引擎。
        String sql = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        int start = sql.indexOf("CREATE TABLE upload_file");
        jdbc.execute(sql.substring(start, sql.indexOf(" ENGINE", start)).replace(" COLLATE utf8mb4_bin", ""));
        var factory = new MybatisSqlSessionFactoryBean();
        var config = new MybatisConfiguration();
        factory.setConfiguration(config);
        factory.setDataSource(db);
        factory.setGlobalConfig(new GlobalConfig().setMetaObjectHandler(new AuditFieldHandler()));
        var session = new SqlSessionTemplate(factory.getObject());
        config.addMapper(UploadFileMapper.class);
        files = session.getMapper(UploadFileMapper.class);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(db));
        local = new LocalFileStorage(new StorageProperties("local",
                new StorageProperties.Local(root.toString(), "/uploads/"), null));
        picture = new MockMultipartFile("file", "demo.jpg", "image/jpeg", ImageProcessorTest.picture("jpeg", 960, 540));
    }

    @Test
    void localUploadStoresKeysAndAuditRecord() throws IOException {
        OperatorContext.setAdminUserId(42L);
        try {
            var result = new ImageUploadService(local, files, transactions).upload("photo", picture);
            UploadFile row = files.selectById(result.id());
            assertEquals("local", row.getStorageType());
            assertEquals("photo", row.getBizType());
            assertEquals("demo.jpg", row.getOriginalName());
            assertEquals("image/jpeg", row.getMimeType());
            assertEquals(42L, row.getCreateUser());
            assertEquals(960, row.getWidth());
            assertEquals(540, row.getHeight());
            assertEquals(picture.getSize(), row.getSizeBytes());
            assertEquals("/uploads/" + row.getPath(), result.url());
            assertEquals("/uploads/" + row.getThumbPath(), result.thumbUrl());
            assertTrue(row.getPath().startsWith("photo/"));
            assertArrayEquals(picture.getBytes(), Files.readAllBytes(root.resolve(row.getPath())));
            var thumb = ImageIO.read(root.resolve(row.getThumbPath()).toFile());
            assertEquals(480, thumb.getWidth());
            assertEquals(270, thumb.getHeight());
        } finally {
            OperatorContext.clear();
        }
    }

    @Test
    void cosUploadRoundTripsBothObjectsAndUsesConfiguredPrefix() throws IOException {
        var client = mock(COSClient.class);
        Map<String, byte[]> objects = new HashMap<>();
        when(client.putObject(eq("demo-123456"), anyString(), any(InputStream.class), any(ObjectMetadata.class)))
                .thenAnswer(call -> {
                    byte[] bytes = call.getArgument(2, InputStream.class).readAllBytes();
                    var metadata = call.getArgument(3, ObjectMetadata.class);
                    assertEquals(bytes.length, metadata.getContentLength());
                    String key = call.getArgument(1);
                    assertEquals(key.endsWith(".png") ? "image/png" : "image/jpeg", metadata.getContentType());
                    objects.put(key, bytes);
                    return null;
                });
        try (var cos = storage(client)) {
            var result = new ImageUploadService(cos, files, transactions).upload("article_cover", picture);
            var row = files.selectById(result.id());
            assertEquals("cos", row.getStorageType());
            assertEquals("https://images.example.org/" + row.getPath(), result.url());
            assertEquals("https://images.example.org/" + row.getThumbPath(), result.thumbUrl());
            assertEquals(2, objects.size());
            assertArrayEquals(picture.getBytes(), objects.get(row.getPath()));
            assertEquals(480, ImageIO.read(new ByteArrayInputStream(objects.get(row.getThumbPath()))).getWidth());
            assertThrows(IllegalArgumentException.class, () -> cos.delete("../other.png"));
        }
        verify(client).shutdown();
    }

    @Test
    void invalidImageNeverWrites() throws IOException {
        var fake = new MockMultipartFile("file", "fake.png", "image/png", picture.getBytes());
        assertThrows(BizException.class, () -> new ImageUploadService(local, files, transactions).upload("photo", fake));
        assertEmpty();
    }

    @Test
    void partialThumbnailWriteLeavesNothing() throws IOException {
        var storage = spy(local);
        doAnswer(call -> {
            call.callRealMethod();
            throw new IOException("模拟落盘后错误");
        }).when(storage).store(anyString(), any(), anyLong(), eq("image/png"));
        assertThrows(BizException.class,
                () -> new ImageUploadService(storage, files, transactions).upload("photo", picture));
        assertEmpty();
    }

    @Test
    void databaseFailureRollsBackRowAndBothFiles() throws IOException {
        var failing = mock(UploadFileMapper.class);
        when(failing.insert(any(UploadFile.class))).thenAnswer(call -> {
            files.insert(call.getArgument(0, UploadFile.class));
            throw new IllegalStateException("模拟写库失败");
        });
        assertThrows(IllegalStateException.class,
                () -> new ImageUploadService(local, failing, transactions).upload("photo", picture));
        assertEmpty();
    }

    @Test
    void cosTimeoutAttemptsBothDeletes() throws IOException {
        var client = mock(COSClient.class);
        when(client.putObject(anyString(), anyString(), any(InputStream.class), any(ObjectMetadata.class)))
                .thenReturn(null).thenThrow(new CosClientException("模拟超时"));
        try (var cos = storage(client)) {
            assertThrows(BizException.class,
                    () -> new ImageUploadService(cos, files, transactions).upload("photo", picture));
            verify(client).deleteObject(eq("demo-123456"), endsWith(".jpg"));
            verify(client).deleteObject(eq("demo-123456"), endsWith(".png"));
        }
        assertEmpty();
    }

    private CosFileStorage storage(COSClient client) {
        return new CosFileStorage(new StorageProperties.Cos("ap-guangzhou", "demo-123456",
                "https://images.example.org/"), client);
    }

    private void assertEmpty() throws IOException {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM upload_file", Integer.class));
        try (var paths = Files.walk(root)) {
            assertFalse(paths.anyMatch(Files::isRegularFile));
        }
    }
}
