package org.sgaa.site.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.service.AdminCategoryService;
import org.sgaa.site.service.AdminSiteSettingService;
import org.sgaa.site.service.SitePublicService;
import org.sgaa.site.service.SiteSettingService;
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

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 分类与站点设置接口的 Spring Security @PreAuthorize 集成测试：
 * 真实走 SecurityConfig + JwtAuthFilter + 方法级权限校验 + H2 数据库，验证只读/无权角色写接口返回 403 且原值不变、
 * 无操作日志；有权角色写入成功、刷新可读回且日志落库。
 */
@SpringJUnitWebConfig(AdminSiteSecurityTest.TestConfig.class)
class AdminSiteSecurityTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
        AdminCategoryController.class, AdminSiteSettingController.class, SiteController.class})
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
            db.setURL("jdbc:h2:mem:site_sec_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
            return db;
        }

        @Bean
        SqlSessionTemplate sqlSessionTemplate(JdbcDataSource db) throws Exception {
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
            return session;
        }

        @Bean
        CategoryMapper categoryMapper(SqlSessionTemplate s) {
            return s.getMapper(CategoryMapper.class);
        }

        @Bean
        SiteSettingMapper siteSettingMapper(SqlSessionTemplate s) {
            return s.getMapper(SiteSettingMapper.class);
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
            Path dir = Files.createTempDirectory("sgaa-site-sec-");
            dir.toFile().deleteOnExit();
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(dir.toString(), "/uploads"), null));
        }

        @Bean
        AdminCategoryService adminCategoryService(CategoryMapper mapper, OperationLogService opLog) {
            return new AdminCategoryService(mapper, opLog, TestAuth.fixedClock());
        }

        @Bean
        AdminSiteSettingService adminSiteSettingService(SiteSettingMapper settings, UploadFileMapper files,
                FileStorage storage, OperationLogService opLog, JsonMapper json) {
            return new AdminSiteSettingService(settings, files, storage, opLog, json, TestAuth.fixedClock());
        }

        @Bean
        SiteSettingService siteSettingService(SiteSettingMapper settings, JsonMapper json) {
            return new SiteSettingService(settings, json);
        }

        @Bean
        SitePublicService sitePublicService(SiteSettingMapper settings, UploadFileMapper files,
                FileStorage storage, JsonMapper json) {
            return new SitePublicService(settings, files, storage, json);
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
    private SysOperationLogMapper logMapper;
    @Autowired
    private AdminCategoryService categoryService;
    @Autowired
    private AdminSiteSettingService siteSettingService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        reset(adminPrincipals);
        var jdbc = new JdbcTemplate(dataSource);
        for (String table : List.of("category", "upload_file", "site_setting", "sys_operation_log")) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
        }
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("category", "upload_file", "site_setting", "sys_operation_log")) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));
        jdbc.execute(extractInsert(v2, "INSERT INTO site_setting"));

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void readOnlyCategoryRoleGets403OnWritesAndLeavesDataUnchanged() throws Exception {
        int beforeCount = categoryService.list(null, null, null).size();
        long firstId = categoryService.list("article", null, null).getFirst().id();
        String originalName = categoryService.list("article", null, null).getFirst().name();

        String bearer = bearerWith("category:view");
        mvc.perform(api(get("/api/admin/categories")).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(beforeCount));

        mvc.perform(api(post("/api/admin/categories")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"article\",\"name\":\"越权分类\",\"sort\":1,\"status\":\"enabled\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(api(put("/api/admin/categories/" + firstId)).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"被篡改\",\"sort\":99,\"status\":\"disabled\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(api(post("/api/admin/categories/" + firstId + "/status")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"disabled\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        // 原值不变且无操作日志
        assertEquals(beforeCount, categoryService.list(null, null, null).size());
        assertEquals(originalName, categoryService.list("article", null, null).getFirst().name());
        assertEquals(0L, logMapper.selectCount(new LambdaQueryWrapper<>()));
    }

    @Test
    void readOnlySiteRoleGets403OnAllSiteAndBannerWritesAndLeavesValuesUnchanged() throws Exception {
        String bearer = bearerWith("site:view");

        mvc.perform(api(get("/api/admin/site-settings")).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.siteName").value("SGAA 校友会"));
        mvc.perform(api(get("/api/admin/site-settings/banner")).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.style").value("ticker"));

        mvc.perform(api(put("/api/admin/site-settings/profile")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteName\":\"被修改\",\"slogan\":\"新口号\",\"intro\":\"新简介\",\"showStats\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mvc.perform(api(put("/api/admin/site-settings/banner")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false,\"style\":\"banner\",\"autoplaySeconds\":8,\"headlinePrefix\":\"快讯\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mvc.perform(api(put("/api/admin/site-settings/about")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mission\":\"被修改\",\"orgStructure\":[],\"milestones\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(api(put("/api/admin/site-settings/join")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conditions\":[\"被修改\"],\"steps\":[],\"benefits\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(api(put("/api/admin/site-settings/contact")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chapters\":[{\"name\":\"分会\",\"contact\":\"x\"}]}"))
                .andExpect(status().isForbidden());
        mvc.perform(api(put("/api/admin/site-settings/icp")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icpNumber\":\"被修改\",\"icpLink\":\"https://beian.miit.gov.cn/\"}"))
                .andExpect(status().isForbidden());

        // 原值全部保留且无操作日志
        var after = siteSettingService.getAll();
        assertEquals("SGAA 校友会", after.profile().siteName());
        assertEquals("", after.profile().slogan());
        assertTrue(after.profile().showStats());
        assertEquals("ticker", after.banner().style());
        assertEquals("", after.about().mission());
        assertTrue(after.join().conditions().isEmpty());
        assertTrue(after.contact().chapters().isEmpty());
        assertEquals("", after.icp().icpNumber());
        assertEquals(0L, logMapper.selectCount(new LambdaQueryWrapper<>()));
    }

    @Test
    void siteSettingAndBannerPermissionsAreEnforcedIndependentlyAndPersist() throws Exception {
        // 仅有 site:view + site:setting：能改站点信息与品牌页，不能改首页轮播
        String siteEditor = bearerWith("site:view", "site:setting");
        mvc.perform(api(put("/api/admin/site-settings/profile")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"siteName":"SGAA 示例校友会","slogan":"同行致远","intro":"校友交流家园",
                                 "secretaryEmail":"demo@example.invalid","reviewEtaText":"1–2 个工作日","showStats":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.siteName").value("SGAA 示例校友会"))
                .andExpect(jsonPath("$.data.showStats").value(false));
        mvc.perform(api(put("/api/admin/site-settings/banner")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false,\"style\":\"banner\",\"autoplaySeconds\":9,\"headlinePrefix\":\"动态\"}"))
                .andExpect(status().isForbidden());
        assertEquals("ticker", siteSettingService.getBanner().style());

        // 仅有 banner:manage：能读写首页轮播，不能读/改 site.profile
        String bannerEditor = bearerWith("banner:manage");
        mvc.perform(api(put("/api/admin/site-settings/banner")).header("Authorization", bannerEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"style\":\"banner\",\"autoplaySeconds\":8,\"headlinePrefix\":\"精选活动\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.style").value("banner"))
                .andExpect(jsonPath("$.data.autoplaySeconds").value(8));
        mvc.perform(api(get("/api/admin/site-settings")).header("Authorization", bannerEditor))
                .andExpect(status().isForbidden());
        mvc.perform(api(put("/api/admin/site-settings/profile")).header("Authorization", bannerEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteName\":\"越权\",\"slogan\":\"越权\",\"intro\":\"越权\",\"showStats\":true}"))
                .andExpect(status().isForbidden());

        // 开关字段漏传时拒绝，而不是按 false 静默关闭
        mvc.perform(api(put("/api/admin/site-settings/profile")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteName\":\"漏传\",\"slogan\":\"漏传\",\"intro\":\"漏传\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(api(put("/api/admin/site-settings/banner")).header("Authorization", bannerEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"style\":\"ticker\",\"autoplaySeconds\":5}"))
                .andExpect(status().isBadRequest());

        // 刷新读回 + 核对两条操作日志
        assertEquals("SGAA 示例校友会", siteSettingService.getProfile().siteName());
        assertEquals("banner", siteSettingService.getBanner().style());
        List<SysOperationLog> logs = logMapper.selectList(
                new LambdaQueryWrapper<SysOperationLog>().orderByAsc(SysOperationLog::getId));
        assertEquals(2, logs.size());
        assertTrue(logs.get(0).getDetail().contains("site.profile"));
        assertTrue(logs.get(1).getDetail().contains("home.banner"));
    }

    @Test
    void guestReadsFooterFilingAndOldAdminPayloadKeepsPsbNumber() throws Exception {
        // 未设置备案号：游客可读，两类备案号都为空串，前台隐藏整块
        mvc.perform(api(get("/api/site/footer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.icpNumber").value(""))
                .andExpect(jsonPath("$.data.icpLink").value(""))
                .andExpect(jsonPath("$.data.psbNumber").value(""))
                .andExpect(jsonPath("$.data.psbLink").value(""));

        String siteEditor = bearerWith("site:view", "site:setting");
        mvc.perform(api(put("/api/admin/site-settings/icp")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"icpNumber":"示例ICP备20260001号-1","icpLink":"",
                                 "psbNumber":"示例公网安备00000000000001号","psbLink":""}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.psbNumber").value("示例公网安备00000000000001号"));
        // 现有管理后台只提交 ICP 两项：公安备案号保留
        mvc.perform(api(put("/api/admin/site-settings/icp")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icpNumber\":\"示例ICP备20260001号-2\",\"icpLink\":\"https://beian.miit.gov.cn/\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.psbNumber").value("示例公网安备00000000000001号"));
        mvc.perform(api(put("/api/admin/site-settings/icp")).header("Authorization", siteEditor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"icpNumber\":\"示例\",\"icpLink\":\"\",\"psbNumber\":\"示例\",\"psbLink\":\"javascript:x\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(api(get("/api/site/footer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.icpNumber").value("示例ICP备20260001号-2"))
                .andExpect(jsonPath("$.data.icpLink").value("https://beian.miit.gov.cn/"))
                .andExpect(jsonPath("$.data.psbNumber").value("示例公网安备00000000000001号"))
                .andExpect(jsonPath("$.data.psbLink").value("https://beian.mps.gov.cn/#/query/webSearch?code=00000000000001"));
    }

    @Test
    void categoryManagerCanCreateUpdateSortAndReadBack() throws Exception {
        String manager = bearerWith("category:view", "category:manage");
        mvc.perform(api(post("/api/admin/categories")).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scope\":\"article\",\"name\":\"校友动态\",\"sort\":5,\"status\":\"enabled\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("校友动态"));

        mvc.perform(api(get("/api/admin/categories").param("scope", "article")).header("Authorization", manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("校友动态"))
                .andExpect(jsonPath("$.data[1].name").value("会务公告"));

        assertEquals(1L, logMapper.selectCount(new LambdaQueryWrapper<SysOperationLog>()
                .eq(SysOperationLog::getModule, "category").eq(SysOperationLog::getAction, "create")));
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
