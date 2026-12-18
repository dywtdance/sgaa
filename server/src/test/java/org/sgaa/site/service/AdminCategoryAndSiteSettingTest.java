package org.sgaa.site.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.site.dto.AdminSiteSettingDto;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.support.TestAuth;
import org.sgaa.system.entity.SysOperationLog;
import org.sgaa.system.mapper.SysOperationLogMapper;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 分类管理与站点设置的持久化集成测试：使用 H2（MySQL 模式）加载真实 V1 建表语句与 V2 预置分类/站点骨架，
 * 验证保存后读回、排序、冲突检查、图片校验与操作日志落库。所有数据均为虚构。
 */
class AdminCategoryAndSiteSettingTest {

    private static final AdminPrincipal ADMIN = new AdminPrincipal(7L, "editor", "测试编辑", false,
            Set.of("category:view", "category:manage", "site:view", "site:setting", "banner:manage"));
    private static final ClientInfo CLIENT = new ClientInfo("10.0.4.1", "JUnit");

    @TempDir
    Path uploadRoot;

    private CategoryMapper categoryMapper;
    private SiteSettingMapper siteSettingMapper;
    private UploadFileMapper uploadFileMapper;
    private SysOperationLogMapper logMapper;
    private AdminCategoryService categoryService;
    private AdminSiteSettingService siteSettingService;

    @BeforeEach
    void setUp() throws Exception {
        var db = new JdbcDataSource();
        db.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(db);
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("category", "upload_file", "site_setting", "sys_operation_log")) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));
        jdbc.execute(extractInsert(v2, "INSERT INTO site_setting"));

        var factory = new MybatisSqlSessionFactoryBean();
        var config = new MybatisConfiguration();
        factory.setConfiguration(config);
        factory.setDataSource(db);
        factory.setGlobalConfig(new GlobalConfig().setMetaObjectHandler(new AuditFieldHandler()));
        var session = new SqlSessionTemplate(factory.getObject());
        config.addMapper(CategoryMapper.class);
        config.addMapper(SiteSettingMapper.class);
        config.addMapper(UploadFileMapper.class);
        config.addMapper(SysOperationLogMapper.class);
        config.addMapper(SysUserMapper.class);

        categoryMapper = session.getMapper(CategoryMapper.class);
        siteSettingMapper = session.getMapper(SiteSettingMapper.class);
        uploadFileMapper = session.getMapper(UploadFileMapper.class);
        logMapper = session.getMapper(SysOperationLogMapper.class);

        JsonMapper jsonMapper = JsonMapper.builder().build();
        OperationLogService opLog = new OperationLogService(logMapper, session.getMapper(SysUserMapper.class), jsonMapper);
        LocalFileStorage storage = new LocalFileStorage(
                new StorageProperties("local", new StorageProperties.Local(uploadRoot.toString(), "/uploads"), null));

        categoryService = new AdminCategoryService(categoryMapper, opLog, TestAuth.fixedClock());
        siteSettingService = new AdminSiteSettingService(siteSettingMapper, uploadFileMapper, storage, opLog, jsonMapper,
                TestAuth.fixedClock());
    }

    @Test
    void categoryCrudSortingFilteringAndOperationLogs() {
        OperatorContext.setAdminUserId(ADMIN.id());
        try {
            // 新建排序为 5 的文章分类，应排在预置的 10/20/30 之前
            AdminCategoryDto.Item created = categoryService.create(ADMIN,
                    new AdminCategoryDto.CreateRequest("article", " 置顶专栏 ", 5, null), CLIENT);
            assertEquals("置顶专栏", created.name());
            assertEquals("enabled", created.status());

            List<AdminCategoryDto.Item> articles = categoryService.list("article", null, null);
            assertEquals(List.of("置顶专栏", "会务公告", "活动纪实", "校友专访"),
                    articles.stream().map(AdminCategoryDto.Item::name).toList());

            // 同板块重名拒绝，不同板块同名允许
            assertEquals(ErrorCode.CONFLICT, assertThrows(BizException.class,
                    () -> categoryService.create(ADMIN, new AdminCategoryDto.CreateRequest("article", "置顶专栏", 15, "enabled"),
                            CLIENT)).getErrorCode());
            AdminCategoryDto.Item photoSameName = categoryService.create(ADMIN,
                    new AdminCategoryDto.CreateRequest("photo", "置顶专栏", 1, "enabled"), CLIENT);
            assertEquals("photo", photoSameName.scope());

            // 修改名称与排序（5 -> 25），应移动到 20 与 30 之间
            AdminCategoryDto.Item updated = categoryService.update(ADMIN, created.id(),
                    new AdminCategoryDto.UpdateRequest("专题报道", 25, "enabled"), CLIENT);
            assertEquals("专题报道", updated.name());
            assertEquals(25, updated.sort());
            List<AdminCategoryDto.Item> reordered = categoryService.list("article", null, null);
            assertEquals(List.of("会务公告", "活动纪实", "专题报道", "校友专访"),
                    reordered.stream().map(AdminCategoryDto.Item::name).toList());

            // 停用与筛选
            categoryService.updateStatus(ADMIN, created.id(), new AdminCategoryDto.StatusRequest("disabled"), CLIENT);
            List<AdminCategoryDto.Item> disabled = categoryService.list("article", "disabled", "专题");
            assertEquals(1, disabled.size());
            assertEquals("disabled", disabled.getFirst().status());

            // 全板块列表按固定板块顺序 + sort 升序排列
            List<AdminCategoryDto.Item> all = categoryService.list(null, null, null);
            assertEquals("article", all.getFirst().scope());
            assertEquals("guestbook", all.getLast().scope());

            // 核对操作日志已落库
            List<SysOperationLog> logs = logMapper.selectList(
                    new LambdaQueryWrapper<SysOperationLog>().eq(SysOperationLog::getModule, "category")
                            .orderByAsc(SysOperationLog::getId));
            assertEquals(List.of("create", "create", "update", "disable"),
                    logs.stream().map(SysOperationLog::getAction).toList());
            assertEquals(ADMIN.id(), logs.getFirst().getUserId());
            assertEquals("category", logs.getFirst().getTargetType());
            assertEquals("10.0.4.1", logs.getFirst().getIp());
        } finally {
            OperatorContext.clear();
        }
    }

    @Test
    void siteSettingsPersistAcrossReloadsResolveImagesAndRecordOperationLogs() {
        OperatorContext.setAdminUserId(ADMIN.id());
        try {
            long qrId = insertUpload("site", "site/2026/12/qr.png", "site/2026/12/qr_t.png");
            long bannerId = insertUpload("site", "site/2026/12/banner.jpg", "site/2026/12/banner_t.png");
            long photoId = insertUpload("photo", "photo/2026/12/other.jpg", "photo/2026/12/other_t.png");

            // 非 site 用途的图片必须拒绝，且原设置不变
            assertEquals(ErrorCode.BAD_REQUEST, assertThrows(BizException.class,
                    () -> siteSettingService.updateProfile(ADMIN, new AdminSiteSettingDto.ProfileRequest(
                            "示例校友会", "示例口号", "示例简介", "demo@example.invalid", photoId, "1 个工作日", true), CLIENT))
                    .getErrorCode());
            assertEquals("SGAA 校友会", siteSettingService.getProfile().siteName());

            // 保存全部设置与品牌页内容
            siteSettingService.updateProfile(ADMIN, new AdminSiteSettingDto.ProfileRequest(
                    "SGAA 校友会（示例）", "同行致远，共叙情谊", "汇聚历届校友与在校师生。", "demo@example.invalid",
                    qrId, "1–2 个工作日完成审核", false), CLIENT);
            siteSettingService.updateBanner(ADMIN, new AdminSiteSettingDto.BannerRequest(
                    true, "banner", 6, "校友快讯", bannerId), CLIENT);
            siteSettingService.updateAbout(ADMIN, new AdminSiteSettingDto.AboutRequest(
                    "联络校友、服务母校",
                    List.of(new AdminSiteSettingDto.OrgItem("理事会", "负责重大事项决策"),
                            new AdminSiteSettingDto.OrgItem("秘书处", "负责日常联络与活动组织")),
                    List.of(new AdminSiteSettingDto.MilestoneItem("2016", "校友会正式成立"),
                            new AdminSiteSettingDto.MilestoneItem("2026", "一期网站上线"))), CLIENT);
            siteSettingService.updateJoin(ADMIN, new AdminSiteSettingDto.JoinRequest(
                    List.of("本校历届毕业生与在校师生"),
                    List.of("填写校友信息并验证邮箱", "等待秘书处审核"),
                    List.of("报名校友活动", "参与文章互动与留言")), CLIENT);
            siteSettingService.updateContact(ADMIN, new AdminSiteSettingDto.ContactRequest(
                    List.of(new AdminSiteSettingDto.ChapterItem("华东示例分会", "east@example.invalid"),
                            new AdminSiteSettingDto.ChapterItem("华南示例分会", "south@example.invalid"))), CLIENT);
            siteSettingService.updateIcp(ADMIN, new AdminSiteSettingDto.IcpRequest(
                    "示例ICP备20260001号", "https://beian.miit.gov.cn/", "示例公网安备00000000000001号", ""), CLIENT);

            // 模拟刷新：重新查询整页设置并核对全部字段和图片预览地址
            AdminSiteSettingDto.AllSettingsView reloaded = siteSettingService.getAll();
            assertEquals("SGAA 校友会（示例）", reloaded.profile().siteName());
            assertEquals("同行致远，共叙情谊", reloaded.profile().slogan());
            assertEquals("demo@example.invalid", reloaded.profile().secretaryEmail());
            assertFalse(reloaded.profile().showStats());
            assertEquals(qrId, reloaded.profile().wechatQrFileId());
            assertNotNull(reloaded.profile().wechatQrImage());
            assertEquals("/uploads/site/2026/12/qr.png", reloaded.profile().wechatQrImage().url());
            assertEquals("/uploads/site/2026/12/qr_t.png", reloaded.profile().wechatQrImage().thumbUrl());

            assertTrue(reloaded.banner().enabled());
            assertEquals("banner", reloaded.banner().style());
            assertEquals(6, reloaded.banner().autoplaySeconds());
            assertEquals("校友快讯", reloaded.banner().headlinePrefix());
            assertEquals(bannerId, reloaded.banner().bannerFileId());
            assertEquals("/uploads/site/2026/12/banner.jpg", reloaded.banner().bannerImage().url());

            assertEquals("联络校友、服务母校", reloaded.about().mission());
            assertEquals(2, reloaded.about().orgStructure().size());
            assertEquals("2026", reloaded.about().milestones().get(1).year());
            assertEquals(2, reloaded.join().steps().size());
            assertEquals("华南示例分会", reloaded.contact().chapters().get(1).name());
            assertEquals("示例ICP备20260001号", reloaded.icp().icpNumber());
            assertEquals("示例公网安备00000000000001号", reloaded.icp().psbNumber());

            // 移除图片后再读回为 null
            siteSettingService.updateBanner(ADMIN, new AdminSiteSettingDto.BannerRequest(
                    false, "ticker", 4, "活动快讯", null), CLIENT);
            assertNull(siteSettingService.getBanner().bannerImage());
            assertNull(siteSettingService.getBanner().bannerFileId());

            // 核对 7 次写入均记录了操作日志
            List<SysOperationLog> logs = logMapper.selectList(
                    new LambdaQueryWrapper<SysOperationLog>().eq(SysOperationLog::getModule, "site")
                            .orderByAsc(SysOperationLog::getId));
            assertEquals(7, logs.size());
            assertTrue(logs.stream().allMatch(l -> "update".equals(l.getAction()) && "site_setting".equals(l.getTargetType())));
            assertTrue(logs.getFirst().getDetail().contains("site.profile"));
            assertTrue(logs.get(1).getDetail().contains("home.banner"));
        } finally {
            OperatorContext.clear();
        }
    }

    private long insertUpload(String bizType, String path, String thumbPath) {
        UploadFile f = new UploadFile();
        f.setStorageType("local");
        f.setPath(path);
        f.setThumbPath(thumbPath);
        f.setOriginalName("demo.png");
        f.setMimeType("image/png");
        f.setSizeBytes(1024L);
        f.setWidth(400);
        f.setHeight(400);
        f.setBizType(bizType);
        uploadFileMapper.insert(f);
        return f.getId();
    }

    static String extractCreateTable(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE " + table);
        int end = sql.indexOf(" ENGINE", start);
        return sql.substring(start, end)
                .replace(" COLLATE utf8mb4_bin", "")
                .replace(" JSON ", " CLOB ");
    }

    static String extractInsert(String sql, String prefix) {
        int start = sql.indexOf(prefix);
        int end = sql.indexOf(";\n", start);
        if (end < 0) {
            end = sql.indexOf(";", start);
        }
        return sql.substring(start, end);
    }
}
