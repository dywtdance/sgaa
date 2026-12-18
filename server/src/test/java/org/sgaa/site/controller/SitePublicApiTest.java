package org.sgaa.site.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.site.dto.AdminSiteSettingDto;
import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.service.AdminSiteSettingService;
import org.sgaa.site.service.SitePublicService;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.support.TestAuth;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 公开品牌页与隐私政策接口集成测试（第 10 步验收标准 2）：
 * 验证游客可访问 /api/site/brand 与 /api/site/privacy，后台修改站点设置后品牌接口立即同步，
 * 未确认隐私正文返回 published=false（待补充），确认发布后对富文本做占位符替换与白名单 XSS 清洗。
 */
@SpringJUnitWebConfig(SitePublicApiTest.TestConfig.class)
class SitePublicApiTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class, SiteController.class})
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
            db.setURL("jdbc:h2:mem:site_pub_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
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
            config.addMapper(SiteSettingMapper.class);
            config.addMapper(UploadFileMapper.class);
            config.addMapper(SysOperationLogMapper.class);
            config.addMapper(SysUserMapper.class);
            return session;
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
        FileStorage fileStorage() throws Exception {
            Path dir = Files.createTempDirectory("sgaa-site-pub-");
            dir.toFile().deleteOnExit();
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(dir.toString(), "/uploads"), null));
        }

        @Bean
        OperationLogService operationLogService(SqlSessionTemplate s, JsonMapper json) {
            return new OperationLogService(s.getMapper(SysOperationLogMapper.class),
                    s.getMapper(SysUserMapper.class), json);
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
    private SiteSettingMapper settings;
    @Autowired
    private UploadFileMapper files;
    @Autowired
    private AdminSiteSettingService adminSiteSettings;

    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        var jdbc = new JdbcTemplate(dataSource);
        for (String table : List.of("upload_file", "site_setting", "sys_operation_log")) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
        }
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("upload_file", "site_setting", "sys_operation_log")) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO site_setting"));

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void guestReadsBrandContentUpdatedByAdminAndResolvedQrUrl() throws Exception {
        // 默认骨架：游客可读
        mvc.perform(api(get("/api/site/brand")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.siteName").value("SGAA 校友会"))
                .andExpect(jsonPath("$.data.wechatQrUrl").doesNotExist());

        // 后台保存品牌页配置与公众号二维码
        UploadFile qr = new UploadFile();
        qr.setStorageType("local");
        qr.setPath("site/2026/12/demo-qr.png");
        qr.setOriginalName("demo-qr.png");
        qr.setMimeType("image/png");
        qr.setSizeBytes(512L);
        qr.setWidth(200);
        qr.setHeight(200);
        qr.setBizType("site");
        files.insert(qr);

        AdminPrincipal admin = new AdminPrincipal(1L, "editor", "示例编辑", false, Set.of("site:view", "site:setting"));
        ClientInfo client = new ClientInfo("10.0.10.1", "JUnit");
        OperatorContext.setAdminUserId(admin.id());
        try {
            adminSiteSettings.updateProfile(admin, new AdminSiteSettingDto.ProfileRequest(
                    "SGAA 校友会", "北江由此出发，欢迎回家", "凝聚历届校友，服务母校发展。",
                    "secretariat@example.invalid", qr.getId(), "1–2 个工作日完成审核", true), client);
            adminSiteSettings.updateAbout(admin, new AdminSiteSettingDto.AboutRequest(
                    "联络校友感情，促进交流合作。",
                    List.of(new AdminSiteSettingDto.OrgItem("理事会", "统筹重大事项与年度规划")),
                    List.of(new AdminSiteSettingDto.MilestoneItem("2026", "校友会一期网站上线"))), client);
            adminSiteSettings.updateJoin(admin, new AdminSiteSettingDto.JoinRequest(
                    List.of("本校历届毕业生与在校师生"),
                    List.of("填写资料并验证邮箱", "等待秘书处审核"),
                    List.of("在线报名校友活动", "参与文章互动与留言")), client);
            adminSiteSettings.updateContact(admin, new AdminSiteSettingDto.ContactRequest(
                    List.of(new AdminSiteSettingDto.ChapterItem("华南示例分会", "south@example.invalid"))), client);
        } finally {
            OperatorContext.clear();
        }

        mvc.perform(api(get("/api/site/brand")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slogan").value("北江由此出发，欢迎回家"))
                .andExpect(jsonPath("$.data.secretaryEmail").value("secretariat@example.invalid"))
                .andExpect(jsonPath("$.data.wechatQrUrl").value("/uploads/site/2026/12/demo-qr.png"))
                .andExpect(jsonPath("$.data.about.mission").value("联络校友感情，促进交流合作。"))
                .andExpect(jsonPath("$.data.about.orgStructure[0].name").value("理事会"))
                .andExpect(jsonPath("$.data.about.milestones[0].year").value("2026"))
                .andExpect(jsonPath("$.data.join.conditions[0]").value("本校历届毕业生与在校师生"))
                .andExpect(jsonPath("$.data.join.steps.length()").value(2))
                .andExpect(jsonPath("$.data.contact.chapters[0].name").value("华南示例分会"));
    }

    @Test
    void privacyPolicyShowsUnpublishedByDefaultAndSanitizesPublishedContent() throws Exception {
        // 默认未确认正文：published=false，正文为空串（前台标示“待补充”）
        mvc.perform(api(get("/api/site/privacy")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.published").value(false))
                .andExpect(jsonPath("$.data.version").doesNotExist())
                .andExpect(jsonPath("$.data.contentHtml").value(""));

        // 模拟校友会确认发布正式版本（含脚本注入与 sgaa-file: 占位符）：输出前清洗并还原图片路径
        settings.update(null, new LambdaUpdateWrapper<SiteSetting>()
                .eq(SiteSetting::getSettingKey, SiteSettingService.PRIVACY_POLICY)
                .set(SiteSetting::getSettingValue, """
                        {"version":"2026.1","effectiveDate":"2026-12-20",
                         "contentHtml":"<h2>信息说明</h2><p>测试正文</p><script>alert(1)</script><img src=\\"sgaa-file:site/2026/12/p.png\\" alt=\\"示意图\\">"}
                        """));

        mvc.perform(api(get("/api/site/privacy")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.published").value(true))
                .andExpect(jsonPath("$.data.version").value("2026.1"))
                .andExpect(jsonPath("$.data.effectiveDate").value("2026-12-20"))
                .andExpect(jsonPath("$.data.contentHtml", containsString("<h2>信息说明</h2>")))
                .andExpect(jsonPath("$.data.contentHtml", containsString("/uploads/site/2026/12/p.png")))
                .andExpect(jsonPath("$.data.contentHtml", not(containsString("<script>"))));
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
    }

    private static String extractCreateTable(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE " + table + " (");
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
