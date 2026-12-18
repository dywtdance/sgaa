package org.sgaa.photo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.photo.dto.AdminPhotoDto;
import org.sgaa.photo.dto.PhotoDto;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.photo.rule.PhotoRules;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.support.TestAuth;
import org.sgaa.system.entity.SysOperationLog;
import org.sgaa.system.mapper.SysOperationLogMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 照片墙前台查询与后台管理的持久化集成测试（H2 MySQL 模式 + V1/V2 真实脚本）。
 * 验证分类筛选、排序、下架不可见、停用分类留存规则、图片用途校验与操作日志落库。所有数据均为虚构。
 */
class PhotoServiceAndAdminTest {

    private static final AdminPrincipal ADMIN = new AdminPrincipal(7L, "photo_admin", "照片管理员", false,
            Set.of("photo:view", "photo:edit", "photo:publish"));
    private static final ClientInfo CLIENT = new ClientInfo("10.0.6.1", "JUnit");

    @TempDir
    Path uploadRoot;

    private CategoryMapper categoryMapper;
    private UploadFileMapper uploadFileMapper;
    private SysOperationLogMapper logMapper;
    private PhotoService photoService;
    private AdminPhotoService adminPhotoService;

    @BeforeEach
    void setUp() throws Exception {
        var db = new JdbcDataSource();
        db.setURL("jdbc:h2:mem:photo_svc_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(db);
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("category", "upload_file", "photo", "sys_operation_log")) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));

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

        PhotoMapper photoMapper = session.getMapper(PhotoMapper.class);
        categoryMapper = session.getMapper(CategoryMapper.class);
        uploadFileMapper = session.getMapper(UploadFileMapper.class);
        logMapper = session.getMapper(SysOperationLogMapper.class);

        JsonMapper jsonMapper = JsonMapper.builder().build();
        OperationLogService opLog = new OperationLogService(logMapper, session.getMapper(SysUserMapper.class), jsonMapper);
        LocalFileStorage storage = new LocalFileStorage(
                new StorageProperties("local", new StorageProperties.Local(uploadRoot.toString(), "/uploads"), null));

        photoService = new PhotoService(photoMapper, categoryMapper, uploadFileMapper, storage);
        adminPhotoService = new AdminPhotoService(photoMapper, categoryMapper, uploadFileMapper, storage, opLog,
                TestAuth.fixedClock());
    }

    @Test
    void categoryFilteringSortingUnpublishedInvisibilityAndOperationLogs() {
        OperatorContext.setAdminUserId(ADMIN.id());
        try {
            List<PhotoDto.CategoryOption> cats = photoService.categories();
            assertEquals(List.of("返校聚会", "行业沙龙", "校园记忆", "文体活动"),
                    cats.stream().map(PhotoDto.CategoryOption::name).toList());
            long campusCatId = cats.get(2).id();
            long eventCatId = cats.get(0).id();

            long tallFile = insertUpload("photo", "photos/2026/12/tall.jpg", "photos/2026/12/tall_t.jpg", 800, 1200);
            long wideFile = insertUpload("photo", "photos/2026/12/wide.jpg", "photos/2026/12/wide_t.jpg", 1600, 900);
            long normalFile = insertUpload("photo", "photos/2026/12/normal.jpg", "photos/2026/12/normal_t.jpg", 1000, 800);

            // 新建默认下架，前台不可见
            AdminPhotoDto.Item p1 = adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                    "银杏大道秋色", campusCatId, tallFile, LocalDate.of(2026, 10, 18), "老校区主道", "秋叶满地", 30), CLIENT);
            AdminPhotoDto.Item p2 = adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                    "图书馆晨曦", campusCatId, wideFile, LocalDate.of(2026, 10, 20), "中心图书馆", "晨光映照", 10), CLIENT);
            AdminPhotoDto.Item p3 = adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                    "秋季校友返校合影", eventCatId, normalFile, LocalDate.of(2026, 11, 2), "大礼堂阶梯", "跨届合影", 20), CLIENT);

            assertEquals(PhotoRules.STATUS_UNPUBLISHED, p1.status());
            assertEquals(PhotoRules.ASPECT_TALL, p1.aspect());
            assertEquals(PhotoRules.ASPECT_WIDE, p2.aspect());
            assertEquals(PhotoRules.ASPECT_NORMAL, p3.aspect());
            assertEquals(0L, photoService.page(null, 1, 12).total());

            // 上架全部三张，前台按 sort 升序展示：图书馆晨曦(10) -> 秋季校友返校合影(20) -> 银杏大道秋色(30)
            adminPhotoService.updateStatus(ADMIN, p1.id(), new AdminPhotoDto.StatusRequest("published"), CLIENT);
            adminPhotoService.updateStatus(ADMIN, p2.id(), new AdminPhotoDto.StatusRequest("published"), CLIENT);
            adminPhotoService.updateStatus(ADMIN, p3.id(), new AdminPhotoDto.StatusRequest("published"), CLIENT);

            PageResult<PhotoDto.PublicItem> allPublished = photoService.page(null, 1, 12);
            assertEquals(3L, allPublished.total());
            assertEquals(List.of("图书馆晨曦", "秋季校友返校合影", "银杏大道秋色"),
                    allPublished.records().stream().map(PhotoDto.PublicItem::title).toList());
            assertEquals("/uploads/photos/2026/12/wide.jpg", allPublished.records().getFirst().url());
            assertEquals("/uploads/photos/2026/12/wide_t.jpg", allPublished.records().getFirst().thumbUrl());

            // 分类筛选：仅看校园风光
            PageResult<PhotoDto.PublicItem> campusOnly = photoService.page(campusCatId, 1, 12);
            assertEquals(2L, campusOnly.total());
            assertEquals(List.of("图书馆晨曦", "银杏大道秋色"),
                    campusOnly.records().stream().map(PhotoDto.PublicItem::title).toList());

            // 调整排序：把银杏大道秋色从 30 调到 5，应跃居第一
            adminPhotoService.updateSort(ADMIN, p1.id(), new AdminPhotoDto.SortRequest(5), CLIENT);
            PageResult<PhotoDto.PublicItem> reordered = photoService.page(null, 1, 12);
            assertEquals(List.of("银杏大道秋色", "图书馆晨曦", "秋季校友返校合影"),
                    reordered.records().stream().map(PhotoDto.PublicItem::title).toList());

            // 下架银杏大道秋色后，前台全部与该分类均立即不可见，后台仍可见
            adminPhotoService.updateStatus(ADMIN, p1.id(), new AdminPhotoDto.StatusRequest("unpublished"), CLIENT);
            assertEquals(List.of("图书馆晨曦", "秋季校友返校合影"),
                    photoService.page(null, 1, 12).records().stream().map(PhotoDto.PublicItem::title).toList());
            assertEquals(List.of("图书馆晨曦"),
                    photoService.page(campusCatId, 1, 12).records().stream().map(PhotoDto.PublicItem::title).toList());
            assertEquals(3L, adminPhotoService.page(null, null, null, 1, 20).total());
            assertEquals(1L, adminPhotoService.page(null, "unpublished", "银杏", 1, 20).total());

            // 核对操作日志全部落库
            List<SysOperationLog> logs = logMapper.selectList(
                    new LambdaQueryWrapper<SysOperationLog>().eq(SysOperationLog::getModule, "photo")
                            .orderByAsc(SysOperationLog::getId));
            assertEquals(List.of("create", "create", "create", "publish", "publish", "publish", "update", "unpublish"),
                    logs.stream().map(SysOperationLog::getAction).toList());
            assertTrue(logs.stream().allMatch(l -> "photo".equals(l.getTargetType()) && "10.0.6.1".equals(l.getIp())));
        } finally {
            OperatorContext.clear();
        }
    }

    @Test
    void validatesFileBizTypeAndDisabledCategoryRetentionRule() {
        OperatorContext.setAdminUserId(ADMIN.id());
        try {
            long campusCatId = photoService.categories().getFirst().id();
            long articleCatId = categoryMapper.selectList(
                    new LambdaQueryWrapper<Category>().eq(Category::getScope, "article")).getFirst().getId();
            long photoFile = insertUpload("photo", "photos/2026/12/ok.jpg", "photos/2026/12/ok_t.jpg", 1200, 800);
            long siteFile = insertUpload("site", "site/2026/12/banner.jpg", "site/2026/12/banner_t.jpg", 1200, 400);

            // 非 photo 用途文件拒绝
            assertEquals(ErrorCode.BAD_REQUEST, assertThrows(BizException.class,
                    () -> adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                            "用途错误", campusCatId, siteFile, null, null, null, 1), CLIENT)).getErrorCode());

            // 非 photo 板块分类拒绝
            assertEquals(ErrorCode.BAD_REQUEST, assertThrows(BizException.class,
                    () -> adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                            "分类板块错误", articleCatId, photoFile, null, null, null, 1), CLIENT)).getErrorCode());

            // 先正常创建，再停用该分类：新建不可再选停用分类，但编辑原照片可保留原分类
            AdminPhotoDto.Item created = adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                    "老照片", campusCatId, photoFile, null, "老校门", null, 1), CLIENT);
            categoryMapper.update(null, new LambdaUpdateWrapper<Category>()
                    .set(Category::getStatus, "disabled")
                    .eq(Category::getId, campusCatId));

            // 停用后前台分类选项不再出现，但后台编辑已有照片保留原分类允许通过
            assertTrue(photoService.categories().stream().noneMatch(c -> c.id() == campusCatId));
            assertEquals(ErrorCode.BAD_REQUEST, assertThrows(BizException.class,
                    () -> adminPhotoService.create(ADMIN, new AdminPhotoDto.SaveRequest(
                            "新照片选停用分类", campusCatId, photoFile, null, null, null, 2), CLIENT)).getErrorCode());

            AdminPhotoDto.Item edited = adminPhotoService.update(ADMIN, created.id(), new AdminPhotoDto.SaveRequest(
                    "老照片（修订）", campusCatId, photoFile, LocalDate.of(2025, 5, 1), "老校门广场", "补充说明", 3), CLIENT);
            assertEquals("老照片（修订）", edited.title());
            assertEquals(campusCatId, edited.categoryId());
            assertEquals("disabled", edited.categoryStatus());

            // 更新时省略 sort 保留原值，不重置为 0
            AdminPhotoDto.Item keptSort = adminPhotoService.update(ADMIN, created.id(), new AdminPhotoDto.SaveRequest(
                    "老照片（再修订）", campusCatId, photoFile, null, null, null, null), CLIENT);
            assertEquals(3, keptSort.sort());
        } finally {
            OperatorContext.clear();
        }
    }

    private long insertUpload(String bizType, String path, String thumbPath, int width, int height) {
        UploadFile f = new UploadFile();
        f.setStorageType("local");
        f.setPath(path);
        f.setThumbPath(thumbPath);
        f.setOriginalName("demo.jpg");
        f.setMimeType("image/jpeg");
        f.setSizeBytes(4096L);
        f.setWidth(width);
        f.setHeight(height);
        f.setBizType(bizType);
        uploadFileMapper.insert(f);
        return f.getId();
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
