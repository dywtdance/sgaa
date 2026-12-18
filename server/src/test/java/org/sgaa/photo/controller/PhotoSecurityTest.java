package org.sgaa.photo.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.photo.entity.Photo;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.photo.service.AdminPhotoService;
import org.sgaa.photo.service.PhotoService;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.support.TestAuth;
import org.sgaa.system.entity.SysOperationLog;
import org.sgaa.system.mapper.SysOperationLogMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.AdminPrincipalService;
import org.sgaa.system.service.OperationLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 照片墙公开接口与后台 @PreAuthorize 权限集成测试：
 * 验证游客可读公开列表且绝不返回未上架项；后台 photo:view / photo:edit / photo:publish 权限严格隔离。
 */
@SpringJUnitWebConfig(PhotoSecurityTest.TestConfig.class)
class PhotoSecurityTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
        PhotoController.class, AdminPhotoController.class})
    static class TestConfig {
        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }

        @Bean
        AuthProperties authProperties() {
            return TestAuth.properties();
        }

        @Bean
        JwtTokenService jwtTokenService() {
            return TestAuth.jwtTokenService();
        }

        @Bean
        AdminPrincipalService adminPrincipalService() {
            return mock(AdminPrincipalService.class);
        }

        @Bean
        MemberPrincipalService memberPrincipalService() {
            return mock(MemberPrincipalService.class);
        }

        @Bean
        JdbcDataSource dataSource() {
            var db = new JdbcDataSource();
            db.setURL("jdbc:h2:mem:photo_sec_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
            return db;
        }

        @Bean
        SqlSessionTemplate sqlSessionTemplate(JdbcDataSource db) throws Exception {
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
            var factory = new MybatisSqlSessionFactoryBean();
            var config = new MybatisConfiguration();
            factory.setConfiguration(config);
            factory.setDataSource(db);
            factory.setPlugins(interceptor);
            factory.setGlobalConfig(new GlobalConfig().setMetaObjectHandler(new AuditFieldHandler()));
            var session = new SqlSessionTemplate(factory.getObject());
            config.addMapper(PhotoMapper.class);
            config.addMapper(CategoryMapper.class);
            config.addMapper(UploadFileMapper.class);
            config.addMapper(SysOperationLogMapper.class);
            config.addMapper(SysUserMapper.class);
            return session;
        }

        @Bean
        PhotoMapper photoMapper(SqlSessionTemplate s) {
            return s.getMapper(PhotoMapper.class);
        }

        @Bean
        CategoryMapper categoryMapper(SqlSessionTemplate s) {
            return s.getMapper(CategoryMapper.class);
        }

        @Bean
        UploadFileMapper uploadFileMapper(SqlSessionTemplate s) {
            return s.getMapper(UploadFileMapper.class);
        }

        @Bean
        SysOperationLogMapper sysOperationLogMapper(SqlSessionTemplate s) {
            return s.getMapper(SysOperationLogMapper.class);
        }

        @Bean
        SysUserMapper sysUserMapper(SqlSessionTemplate s) {
            return s.getMapper(SysUserMapper.class);
        }

        @Bean
        OperationLogService operationLogService(SysOperationLogMapper logs, SysUserMapper users, JsonMapper json) {
            return new OperationLogService(logs, users, json);
        }

        @Bean
        FileStorage fileStorage() throws Exception {
            Path dir = Files.createTempDirectory("sgaa-photo-sec-");
            dir.toFile().deleteOnExit();
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(dir.toString(), "/uploads"), null));
        }

        @Bean
        PhotoService photoService(PhotoMapper photos, CategoryMapper categories, UploadFileMapper files,
                FileStorage storage) {
            return new PhotoService(photos, categories, files, storage);
        }

        @Bean
        AdminPhotoService adminPhotoService(PhotoMapper photos, CategoryMapper categories, UploadFileMapper files,
                FileStorage storage, OperationLogService opLog) {
            return new AdminPhotoService(photos, categories, files, storage, opLog, TestAuth.fixedClock());
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcDataSource dataSource;
    @Autowired
    private JwtTokenService tokens;
    @Autowired
    private AdminPrincipalService adminPrincipals;
    @Autowired
    private PhotoMapper photoMapper;
    @Autowired
    private CategoryMapper categoryMapper;
    @Autowired
    private UploadFileMapper uploadFileMapper;
    @Autowired
    private SysOperationLogMapper logMapper;

    private MockMvc mvc;
    private long photoCatId;
    private long photoFileId;
    private long existingPhotoId;

    @BeforeEach
    void setUp() throws Exception {
        reset(adminPrincipals);
        var jdbc = new JdbcTemplate(dataSource);
        for (String table : List.of("photo", "category", "upload_file", "sys_operation_log")) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
        }
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("category", "upload_file", "photo", "sys_operation_log")) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));

        photoCatId = categoryMapper.selectList(
                new LambdaQueryWrapper<Category>().eq(Category::getScope, "photo").orderByAsc(Category::getSort))
                .getFirst().getId();

        UploadFile f = new UploadFile();
        f.setStorageType("local");
        f.setPath("photos/2026/12/seed.jpg");
        f.setThumbPath("photos/2026/12/seed_t.jpg");
        f.setOriginalName("seed.jpg");
        f.setMimeType("image/jpeg");
        f.setSizeBytes(2048L);
        f.setWidth(1200);
        f.setHeight(900);
        f.setBizType("photo");
        uploadFileMapper.insert(f);
        photoFileId = f.getId();

        Photo p = new Photo();
        p.setTitle("未上架示例照");
        p.setCategoryId(photoCatId);
        p.setFileId(photoFileId);
        p.setStatus("unpublished");
        p.setSort(10);
        photoMapper.insert(p);
        existingPhotoId = p.getId();

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void guestCanReadPublicEndpointsAndNeverSeesUnpublishedPhotos() throws Exception {
        mvc.perform(api(get("/api/photos/categories")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4));

        // 仅有一条未上架记录时，前台返回空
        mvc.perform(api(get("/api/photos")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records.length()").value(0));

        // 后台管理员接口未登录必须返回 401
        mvc.perform(api(get("/api/admin/photos")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void readOnlyPhotoRoleGets403OnWritesAndLeavesDataUnchanged() throws Exception {
        String viewer = bearerWith("photo:view");

        mvc.perform(api(get("/api/admin/photos/categories")).header("Authorization", viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4));
        mvc.perform(api(get("/api/admin/photos")).header("Authorization", viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mvc.perform(api(post("/api/admin/photos")).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"越权新建\",\"categoryId\":" + photoCatId + ",\"fileId\":" + photoFileId + ",\"sort\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(api(put("/api/admin/photos/" + existingPhotoId)).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"越权修改\",\"categoryId\":" + photoCatId + ",\"fileId\":" + photoFileId + ",\"sort\":2}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(api(put("/api/admin/photos/" + existingPhotoId + "/sort")).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sort\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(api(post("/api/admin/photos/" + existingPhotoId + "/status")).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"published\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        Photo after = photoMapper.selectById(existingPhotoId);
        assertEquals("未上架示例照", after.getTitle());
        assertEquals("unpublished", after.getStatus());
        assertEquals(10, after.getSort());
        assertEquals(1L, photoMapper.selectCount(new LambdaQueryWrapper<>()));
        assertEquals(0L, logMapper.selectCount(new LambdaQueryWrapper<>()));
    }

    @Test
    void editAndPublishPermissionsAreEnforcedIndependently() throws Exception {
        // 仅有 photo:edit：可以新建、编辑、调序，不能上下架
        String editor = bearerWith("photo:edit");
        mvc.perform(api(post("/api/admin/photos")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"新拍校园照\",\"categoryId\":" + photoCatId + ",\"fileId\":" + photoFileId + ",\"sort\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("unpublished"));

        mvc.perform(api(put("/api/admin/photos/" + existingPhotoId + "/sort")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sort\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sort").value(3));

        mvc.perform(api(post("/api/admin/photos/" + existingPhotoId + "/status")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"published\"}"))
                .andExpect(status().isForbidden());
        assertEquals("unpublished", photoMapper.selectById(existingPhotoId).getStatus());

        // 仅有 photo:publish：可以上架，不能新建或编辑
        String publisher = bearerWith("photo:publish");
        mvc.perform(api(post("/api/admin/photos/" + existingPhotoId + "/status")).header("Authorization", publisher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"published\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("published"));

        mvc.perform(api(post("/api/admin/photos")).header("Authorization", publisher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"无编辑权\",\"categoryId\":" + photoCatId + ",\"fileId\":" + photoFileId + ",\"sort\":1}"))
                .andExpect(status().isForbidden());

        // 上架后前台立即可见
        mvc.perform(api(get("/api/photos")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("未上架示例照"));

        assertEquals(3L, logMapper.selectCount(new LambdaQueryWrapper<SysOperationLog>()
                .eq(SysOperationLog::getModule, "photo")));
    }

    private String bearerWith(String... permissions) {
        AdminPrincipal principal = new AdminPrincipal(9L, "tester", "测试员", false, Set.of(permissions));
        when(adminPrincipals.load(anyLong())).thenReturn(Optional.of(principal));
        return "Bearer " + tokens.issue(TokenRealm.ADMIN, 9L).value();
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
    }

    private static String extractCreateTable(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE " + table);
        int end = sql.indexOf(" ENGINE", start);
        return sql.substring(start, end)
                .replace(" COLLATE utf8mb4_bin", "")
                .replace(" JSON ", " CLOB ");
    }

    private static String extractInsert(String sql, String prefix) {
        int start = sql.indexOf(prefix);
        int end = sql.indexOf(";\n", start);
        if (end < 0) {
            end = sql.indexOf(";", start);
        }
        return sql.substring(start, end);
    }
}
