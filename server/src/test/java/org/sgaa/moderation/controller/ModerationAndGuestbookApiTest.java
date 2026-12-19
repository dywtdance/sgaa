package org.sgaa.moderation.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleFavoriteMapper;
import org.sgaa.article.mapper.ArticleLikeMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.service.ArticleContent;
import org.sgaa.article.service.ArticleQueryService;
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
import org.sgaa.interaction.controller.ArticleCommentController;
import org.sgaa.interaction.controller.GuestbookController;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.mapper.GuestbookCounterMapper;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.service.ArticleCommentService;
import org.sgaa.interaction.service.GuestbookService;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.moderation.mapper.ModerationQueryMapper;
import org.sgaa.moderation.mapper.SensitiveWordMapper;
import org.sgaa.moderation.service.AdminModerationService;
import org.sgaa.moderation.service.AdminSensitiveWordService;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 第 09 步留言板与评论治理接口级测试：
 * 真实走 SecurityConfig 两条过滤链、JwtAuthFilter、方法级 @PreAuthorize、GlobalExceptionHandler，
 * 数据库为 H2（MySQL 模式）加载真实 V1 建表与 V2 预置分类。
 *
 * <p>覆盖任务单 docs/plan/09-moderation.md 验收项：
 * 1. 角色权限矩阵（游客 401、待审/驳回 40301、停用 40302、认证会员放行）；
 * 2. 敏感词大小写与空格（含全角空格）变体拦截；
 * 3. 后台复核、隐藏（含非管理员列表/详情/回复/直接接口彻底不可见）、恢复可见、计数与通知同步；
 * 4. 敏感词增删改查、独立权限注解隔离与治理操作日志。
 */
@SpringJUnitWebConfig(ModerationAndGuestbookApiTest.TestConfig.class)
class ModerationAndGuestbookApiTest {

    private static final long APPROVED = 1;
    private static final long PENDING = 2;
    private static final long REJECTED = 3;
    private static final long DISABLED = 4;
    private static final long APPROVED_STAFF = 5;

    private static final Map<Long, String> MEMBER_STATUS = Map.of(
            APPROVED, "approved",
            PENDING, "pending",
            REJECTED, "rejected",
            DISABLED, "disabled",
            APPROVED_STAFF, "approved");

    private static final List<String> TABLES = List.of(
            "article", "article_like", "article_favorite", "category", "upload_file", "site_setting",
            "guestbook_post", "comment", "sensitive_word", "notification", "sys_operation_log", "sys_user", "member");

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
        GuestbookController.class, ArticleCommentController.class, AdminModerationController.class})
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
            db.setURL("jdbc:h2:mem:moderation_api_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
            return db;
        }

        @Bean
        SqlSessionTemplate sqlSessionTemplate(JdbcDataSource db) throws Exception {
            var factory = new MybatisSqlSessionFactoryBean();
            var config = new MybatisConfiguration();
            factory.setConfiguration(config);
            factory.setDataSource(db);
            factory.setGlobalConfig(new GlobalConfig().setMetaObjectHandler(new AuditFieldHandler()));
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.H2));
            factory.setPlugins(interceptor);
            var session = new SqlSessionTemplate(factory.getObject());
            for (Class<?> mapper : List.of(
                    ArticleMapper.class, ArticleLikeMapper.class, ArticleFavoriteMapper.class,
                    ArticleCounterMapper.class, CategoryMapper.class, UploadFileMapper.class,
                    SiteSettingMapper.class, GuestbookPostMapper.class, GuestbookCounterMapper.class,
                    CommentMapper.class, SensitiveWordMapper.class, ModerationQueryMapper.class,
                    NotificationMapper.class, SysOperationLogMapper.class, SysUserMapper.class, MemberMapper.class)) {
                config.addMapper(mapper);
            }
            return session;
        }

        @Bean
        FileStorage fileStorage() throws Exception {
            Path dir = Files.createTempDirectory("sgaa-moderation-api-");
            dir.toFile().deleteOnExit();
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(dir.toString(), "/uploads"), null));
        }

        @Bean
        SensitiveWordService sensitiveWordService(SqlSessionTemplate s) {
            return new SensitiveWordService(s.getMapper(SensitiveWordMapper.class));
        }

        @Bean
        OperationLogService operationLogService(SqlSessionTemplate s, JsonMapper json) {
            return new OperationLogService(s.getMapper(SysOperationLogMapper.class), s.getMapper(SysUserMapper.class),
                    json);
        }

        @Bean
        NotificationService notificationService(SqlSessionTemplate s) {
            return new NotificationService(s.getMapper(NotificationMapper.class));
        }

        @Bean
        MemberAvatarResolver memberAvatarResolver(SqlSessionTemplate s, FileStorage storage) {
            return new MemberAvatarResolver(s.getMapper(UploadFileMapper.class), storage);
        }

        @Bean
        GuestbookService guestbookService(SqlSessionTemplate s, SensitiveWordService words,
                MemberAvatarResolver avatarResolver) {
            return new GuestbookService(
                    s.getMapper(GuestbookPostMapper.class),
                    s.getMapper(GuestbookCounterMapper.class),
                    s.getMapper(CommentMapper.class),
                    s.getMapper(CategoryMapper.class),
                    s.getMapper(MemberMapper.class),
                    s.getMapper(SysUserMapper.class),
                    words,
                    avatarResolver);
        }

        @Bean
        ArticleQueryService articleQueryService(SqlSessionTemplate s, JsonMapper json, FileStorage storage) {
            return new ArticleQueryService(
                    s.getMapper(ArticleMapper.class),
                    s.getMapper(ArticleLikeMapper.class),
                    s.getMapper(ArticleFavoriteMapper.class),
                    s.getMapper(CategoryMapper.class),
                    s.getMapper(UploadFileMapper.class),
                    new SiteSettingService(s.getMapper(SiteSettingMapper.class), json),
                    new ArticleContent(storage));
        }

        @Bean
        ArticleCommentService articleCommentService(ArticleQueryService query, SqlSessionTemplate s,
                SensitiveWordService words, MemberAvatarResolver avatarResolver) {
            return new ArticleCommentService(
                    query,
                    s.getMapper(ArticleCounterMapper.class),
                    s.getMapper(CommentMapper.class),
                    s.getMapper(MemberMapper.class),
                    s.getMapper(SysUserMapper.class),
                    words,
                    avatarResolver);
        }

        @Bean
        AdminModerationService adminModerationService(SqlSessionTemplate s, NotificationService notify,
                OperationLogService log) {
            return new AdminModerationService(
                    s.getMapper(ModerationQueryMapper.class),
                    s.getMapper(GuestbookPostMapper.class),
                    s.getMapper(CommentMapper.class),
                    s.getMapper(ArticleMapper.class),
                    s.getMapper(ArticleCounterMapper.class),
                    s.getMapper(GuestbookCounterMapper.class),
                    s.getMapper(CategoryMapper.class),
                    s.getMapper(MemberMapper.class),
                    s.getMapper(SysUserMapper.class),
                    notify,
                    log,
                    TestAuth.fixedClock());
        }

        @Bean
        AdminSensitiveWordService adminSensitiveWordService(SqlSessionTemplate s, OperationLogService log) {
            return new AdminSensitiveWordService(
                    s.getMapper(SensitiveWordMapper.class),
                    log,
                    TestAuth.fixedClock());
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
    private MemberPrincipalService memberPrincipals;
    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mvc;
    private JdbcTemplate jdbc;
    private long nextAdminId = 200;

    @BeforeEach
    void setUp() throws Exception {
        reset(adminPrincipals, memberPrincipals);
        when(memberPrincipals.load(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            String status = MEMBER_STATUS.get(id);
            return status == null ? Optional.empty() : Optional.of(new MemberPrincipal(id, status, false));
        });

        jdbc = new JdbcTemplate(dataSource);
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : TABLES) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
            jdbc.execute(createTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));
        jdbc.execute(extractInsert(v2, "INSERT INTO site_setting"));

        MEMBER_STATUS.forEach((id, status) -> jdbc.update("""
                INSERT INTO member (id, username, nickname, real_name, grad_year, major, password_hash, status, submitted_at)
                VALUES (?, ?, ?, ?, 2016, '信息学院 · 计算机科学', '{noop}x', ?, '2026-08-01 10:00:00')
                """, id, "member" + id, "校友" + id, "测试真名" + id, status));

        jdbc.update("""
                INSERT INTO sys_user (id, username, password_hash, real_name, member_id, status)
                VALUES (10, 'staff_admin', '{noop}x', '陈理事', ?, 'enabled')
                """, APPROVED_STAFF);

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    // ------------------------------------------------------------ 验收 1：角色权限矩阵与基本留言/回复

    @Test
    void guestbookWriteFollowsRolePermissionMatrixAndAllowsApprovedMembers() throws Exception {
        long catId = guestbookCategoryId("校友问候");
        long existingPost = insertPost(APPROVED, catId, "欢迎校友们多回母校看看", "approved", "pending");

        // 游客、待审核、已驳回、已停用：可浏览列表/详情/回复/主题，但不能发布留言或回复
        Object[][] denied = {
            {null, 401, 40100},
            {PENDING, 403, 40301},
            {REJECTED, 403, 40301},
            {DISABLED, 403, 40302}
        };
        for (Object[] row : denied) {
            Long member = (Long) row[0];
            int http = (int) row[1];
            int code = (int) row[2];

            perform(get("/api/guestbook/categories"), member)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(4));
            perform(get("/api/guestbook"), member)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1));
            perform(get("/api/guestbook/" + existingPost), member)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content").value("欢迎校友们多回母校看看"));
            perform(get("/api/guestbook/" + existingPost + "/comments"), member)
                    .andExpect(status().isOk());

            perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("categoryId", catId, "content", "未认证留言"))), member)
                    .andExpect(status().is(http))
                    .andExpect(jsonPath("$.code").value(code));
            perform(post("/api/guestbook/" + existingPost + "/comments").contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("content", "未认证回复"))), member)
                    .andExpect(status().is(http))
                    .andExpect(jsonPath("$.code").value(code));
        }
        assertEquals(1, count("SELECT COUNT(*) FROM guestbook_post"));
        assertEquals(0, count("SELECT COUNT(*) FROM comment"));

        // 认证会员发表主留言与回复：立即公开且进入待复核队列
        long createdId = extractId(perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("categoryId", catId, "content", "周末一起回母校走走"))), APPROVED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryName").value("校友问候"))
                .andExpect(jsonPath("$.data.authorName").value("校友1 · 2016 届"))
                .andExpect(jsonPath("$.data.mine").value(true))
                .andExpect(jsonPath("$.data.staff").value(false)));

        assertEquals("approved|pending", jdbc.queryForObject(
                "SELECT CONCAT(status, '|', review_status) FROM guestbook_post WHERE id = ?", String.class, createdId));

        // 后台人员以关联会员账号回复，带「管理员」标记
        perform(post("/api/guestbook/" + createdId + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "秘书处欢迎大家回来"))), APPROVED_STAFF)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staff").value(true))
                .andExpect(jsonPath("$.data.mine").value(true));

        assertEquals(1, count("SELECT comment_count FROM guestbook_post WHERE id = ?", createdId));
        perform(get("/api/guestbook/" + createdId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.commentCount").value(1))
                .andExpect(jsonPath("$.data.comments[0].content").value("秘书处欢迎大家回来"))
                .andExpect(jsonPath("$.data.comments[0].staff").value(true));

        // 非留言板分类或已停用分类拒绝发布
        perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("categoryId", 1, "content", "用文章分类"))), APPROVED)
                .andExpect(status().isBadRequest());
        jdbc.update("UPDATE category SET status = 'disabled' WHERE id = ?", catId);
        perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("categoryId", catId, "content", "用停用标签"))), APPROVED)
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------ 验收 1：敏感词大小写与空格变体拦截

    @Test
    void sensitiveWordBlocksCaseAndWhitespaceVariantsAcrossPostsRepliesAndArticleComments() throws Exception {
        String wordAdmin = adminBearer("sensitive-word:manage");
        // 通过后台接口新增含大小写和空格的词，入库后自动标准化为小写去空格
        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", wordAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", " Sp Am "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.word").value("spam"));
        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", wordAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", "刷　单"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.word").value("刷单"));

        long postId = insertPost(APPROVED, guestbookCategoryId("校友问候"), "正常公开留言", "approved", "reviewed");
        long articleId = insertArticle("返校日活动纪实", "published");

        for (String badText : List.of("这里有 S p A m 广告", "SPAM链接", "一起 刷 单 赚外快", "兼职刷\u3000单")) {
            perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("content", badText))), APPROVED)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
            perform(post("/api/guestbook/" + postId + "/comments").contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("content", badText))), APPROVED)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
            perform(post("/api/articles/" + articleId + "/comments").contentType(MediaType.APPLICATION_JSON)
                    .content(json(Map.of("content", badText))), APPROVED)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }

        // 空内容与超 500 字同样拒绝
        perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "   \u3000 "))), APPROVED)
                .andExpect(status().isBadRequest());
        perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "字".repeat(501)))), APPROVED)
                .andExpect(status().isBadRequest());

        assertEquals(1, count("SELECT COUNT(*) FROM guestbook_post"));
        assertEquals(0, count("SELECT COUNT(*) FROM comment"));
    }

    // ------------------------------------------------------------ 验收 2：后台复核、下架彻底不可见、恢复可见与日志通知

    @Test
    void hideRemovesContentEverywhereForNonAdminsAndRestoreMakesItVisibleAgain() throws Exception {
        String admin = adminBearer("comment:view", "comment:moderate");
        long catId = guestbookCategoryId("校园回忆");
        long articleId = insertArticle("校园秋色纪实", "published");

        long postId = extractId(perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("categoryId", catId, "content", "北江边的红叶真美"))), APPROVED)
                .andExpect(status().isOk()));
        long replyId = extractId(perform(post("/api/guestbook/" + postId + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "明年返校一起去拍照"))), APPROVED)
                .andExpect(status().isOk()));
        long articleCommentId = extractId(perform(post("/api/articles/" + articleId + "/comments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "文章写得很温暖"))), APPROVED)
                .andExpect(status().isOk()));

        // 后台待复核队列汇总 3 条
        mvc.perform(api(get("/api/admin/moderation/items")).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.pendingCount").value(3));

        // 1) 复核通过文章评论
        mvc.perform(api(post("/api/admin/moderation/comment/" + articleCommentId + "/review"))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewStatus").value("reviewed"))
                .andExpect(jsonPath("$.data.status").value("approved"));
        mvc.perform(api(get("/api/admin/moderation/items").param("reviewStatus", "pending"))
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.pendingCount").value(2));

        // 2) 下架留言回复：从所有非管理员列表、详情、回复接口消失，计数归零，发通知并记日志
        mvc.perform(api(post("/api/admin/moderation/comment/" + replyId + "/hide"))
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "内容与主题无关"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("hidden"))
                .andExpect(jsonPath("$.data.reviewStatus").value("reviewed"))
                .andExpect(jsonPath("$.data.hideReason").value("内容与主题无关"));

        assertEquals(0, count("SELECT comment_count FROM guestbook_post WHERE id = ?", postId));
        for (Long viewer : new Long[] {null, PENDING, APPROVED}) {
            perform(get("/api/guestbook"), viewer)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.records[0].commentCount").value(0))
                    .andExpect(jsonPath("$.data.records[0].comments.length()").value(0));
            perform(get("/api/guestbook/" + postId), viewer)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.comments.length()").value(0));
            perform(get("/api/guestbook/" + postId + "/comments"), viewer)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        }

        // 3) 下架主留言：列表消失，直接请求详情 / 回复列表 / 发表回复全部 404
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/hide"))
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "临时隐藏"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("hidden"));

        for (Long viewer : new Long[] {null, PENDING, APPROVED}) {
            perform(get("/api/guestbook"), viewer)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
            perform(get("/api/guestbook/" + postId), viewer)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(40400));
            perform(get("/api/guestbook/" + postId + "/comments"), viewer)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(40400));
        }
        perform(post("/api/guestbook/" + postId + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "试图回复已下架留言"))), APPROVED)
                .andExpect(status().isNotFound());

        // 已下架内容不能直接复核通过
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/review"))
                        .header("Authorization", admin))
                .andExpect(status().isBadRequest());

        // 4) 下架文章评论：文章评论列表消失且文章评论计数减 1
        mvc.perform(api(post("/api/admin/moderation/comment/" + articleCommentId + "/hide"))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("hidden"));
        assertEquals(0, count("SELECT comment_count FROM article WHERE id = ?", articleId));
        perform(get("/api/articles/" + articleId + "/comments"), APPROVED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 重复下架幂等，不重复扣减计数也不重复记日志
        mvc.perform(api(post("/api/admin/moderation/comment/" + articleCommentId + "/hide"))
                        .header("Authorization", admin))
                .andExpect(status().isOk());
        assertEquals(0, count("SELECT comment_count FROM article WHERE id = ?", articleId));

        // 5) 恢复上架：主留言、留言回复、文章评论全部重新可见，计数恢复，通知与操作日志完整
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/restore"))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("approved"))
                .andExpect(jsonPath("$.data.hideReason").doesNotExist());
        mvc.perform(api(post("/api/admin/moderation/comment/" + replyId + "/restore"))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("approved"));
        mvc.perform(api(post("/api/admin/moderation/comment/" + articleCommentId + "/restore"))
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("approved"));

        assertEquals(1, count("SELECT comment_count FROM guestbook_post WHERE id = ?", postId));
        assertEquals(1, count("SELECT comment_count FROM article WHERE id = ?", articleId));
        perform(get("/api/guestbook/" + postId), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.comments[0].id").value(replyId));
        perform(get("/api/articles/" + articleId + "/comments"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 核对站内通知（3 条下架 + 3 条恢复）与后台操作日志
        assertEquals(3, count("SELECT COUNT(*) FROM notification WHERE type = 'content.hidden' AND target_member_id = ?",
                APPROVED));
        assertEquals(3, count("SELECT COUNT(*) FROM notification WHERE type = 'content.restored' AND target_member_id = ?",
                APPROVED));
        String hideNotice = jdbc.queryForObject(
                "SELECT content FROM notification WHERE type = 'content.hidden' AND biz_type = 'comment' AND biz_id = ? ORDER BY id DESC LIMIT 1",
                String.class, replyId);
        assertTrue(hideNotice != null && hideNotice.contains("内容与主题无关"));

        List<String> actions = jdbc.queryForList(
                "SELECT action FROM sys_operation_log WHERE module = 'comment' ORDER BY id", String.class);
        assertEquals(List.of("review", "hide", "hide", "hide", "restore", "restore", "restore"), actions);

        // 筛选来源、状态与关键词（含 % 字面量转义）
        mvc.perform(api(get("/api/admin/moderation/items").param("source", "article_comment"))
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].targetTitle").value("校园秋色纪实"));
        mvc.perform(api(get("/api/admin/moderation/items").param("keyword", "%"))
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.data.total").value(0));
    }

    // ------------------------------------------------------------ 后台权限隔离与敏感词 CRUD

    @Test
    void adminModerationAndSensitiveWordsEnforceIndependentPermissionsAndLogging() throws Exception {
        long postId = insertPost(APPROVED, guestbookCategoryId("活动建议"), "建议增加羽毛球联谊赛", "approved", "pending");
        String viewerOnly = adminBearer("comment:view");
        String moderatorOnly = adminBearer("comment:moderate");
        String wordManagerOnly = adminBearer("sensitive-word:manage");

        // 仅 comment:view：可读队列和敏感词，写操作全部 403
        mvc.perform(api(get("/api/admin/moderation/items")).header("Authorization", viewerOnly))
                .andExpect(status().isOk());
        mvc.perform(api(get("/api/admin/moderation/sensitive-words")).header("Authorization", viewerOnly))
                .andExpect(status().isOk());
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/hide")).header("Authorization", viewerOnly))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40300));
        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", viewerOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", "赌博"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40300));

        // 仅 comment:moderate：不能看敏感词或改敏感词，不能看列表，但能复核
        mvc.perform(api(get("/api/admin/moderation/items")).header("Authorization", moderatorOnly))
                .andExpect(status().isForbidden());
        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", moderatorOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", "赌博"))))
                .andExpect(status().isForbidden());
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/review")).header("Authorization", moderatorOnly))
                .andExpect(status().isOk());

        // 仅 sensitive-word:manage：不能看复核队列或下架内容，可完整增删改查敏感词
        mvc.perform(api(get("/api/admin/moderation/items")).header("Authorization", wordManagerOnly))
                .andExpect(status().isForbidden());
        mvc.perform(api(post("/api/admin/moderation/guestbook_post/" + postId + "/hide")).header("Authorization", wordManagerOnly))
                .andExpect(status().isForbidden());

        // 空词拒绝
        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", wordManagerOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", "   "))))
                .andExpect(status().isBadRequest());

        // 新增、重复词拦截、修改、删除
        long wordId = extractId(mvc.perform(api(post("/api/admin/moderation/sensitive-words"))
                        .header("Authorization", wordManagerOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", " 代开发票 "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.word").value("代开发票")));

        mvc.perform(api(post("/api/admin/moderation/sensitive-words")).header("Authorization", wordManagerOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", "代 开 发 票"))))
                .andExpect(status().isConflict());

        mvc.perform(api(put("/api/admin/moderation/sensitive-words/" + wordId)).header("Authorization", wordManagerOnly)
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("word", " TestWord "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.word").value("testword"));

        mvc.perform(api(get("/api/admin/moderation/sensitive-words").param("keyword", "TEST"))
                        .header("Authorization", wordManagerOnly))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].word").value("testword"));

        mvc.perform(api(delete("/api/admin/moderation/sensitive-words/" + wordId)).header("Authorization", wordManagerOnly))
                .andExpect(status().isOk());

        // 删除后该词不再拦截新留言
        perform(post("/api/guestbook").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", "包含 Test Word 的正常说明"))), APPROVED)
                .andExpect(status().isOk());

        List<String> wordActions = jdbc.queryForList(
                "SELECT action FROM sys_operation_log WHERE module = 'sensitive_word' ORDER BY id", String.class);
        assertEquals(List.of("create", "update", "delete"), wordActions);
        assertFalse(jdbc.queryForList("SELECT id FROM sensitive_word", Long.class).contains(wordId));
    }

    // ------------------------------------------------------------ 工具

    private ResultActions perform(MockHttpServletRequestBuilder request, Long memberId) throws Exception {
        if (memberId != null) {
            request.header("Authorization", "Bearer " + tokens.issue(TokenRealm.MEMBER, memberId).value());
        }
        return mvc.perform(api(request));
    }

    private String adminBearer(String... permissions) {
        long id = nextAdminId++;
        AdminPrincipal principal = new AdminPrincipal(id, "admin" + id, "管理员" + id, false, Set.of(permissions));
        when(adminPrincipals.load(id)).thenReturn(Optional.of(principal));
        return "Bearer " + tokens.issue(TokenRealm.ADMIN, id).value();
    }

    private long guestbookCategoryId(String name) {
        Long id = jdbc.queryForObject(
                "SELECT id FROM category WHERE scope = 'guestbook' AND name = ?", Long.class, name);
        return id == null ? 0L : id;
    }

    private long insertPost(long memberId, Long categoryId, String content, String status, String reviewStatus) {
        jdbc.update("""
                INSERT INTO guestbook_post (member_id, category_id, content, status, review_status)
                VALUES (?, ?, ?, ?, ?)
                """, memberId, categoryId, content, status, reviewStatus);
        return jdbc.queryForObject("SELECT MAX(id) FROM guestbook_post", Long.class);
    }

    private long insertArticle(String title, String status) {
        jdbc.update("""
                INSERT INTO article (type, title, summary, category_id, author_name, content_html, status, published_at)
                VALUES ('rich', ?, '摘要', 1, '秘书处', '<p>正文</p>', ?, '2026-09-01 09:00:00')
                """, title, status);
        return jdbc.queryForObject("SELECT MAX(id) FROM article", Long.class);
    }

    private long extractId(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return jsonMapper.readTree(body).path("data").path("id").asLong();
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private String json(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder request) {
        return request.contextPath("/api");
    }

    private static String createTable(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE " + table + " (");
        int end = sql.indexOf(" ENGINE", start);
        String ddl = sql.substring(start, end)
                .replace(" COLLATE utf8mb4_bin", "")
                .replace(" JSON ", " CLOB ");
        if ("member".equals(table)) {
            ddl = ddl.replaceAll("(?s)\\s*email_verified_key\\s+VARCHAR\\(128\\)\\s+GENERATED.*?STORED\\s+COMMENT '[^']*',", "")
                    .replaceAll(",\\s*UNIQUE KEY uk_member_email_verified \\(email_verified_key\\)", "");
        }
        return ddl;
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
