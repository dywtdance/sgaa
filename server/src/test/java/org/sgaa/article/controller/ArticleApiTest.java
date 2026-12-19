package org.sgaa.article.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleFavoriteMapper;
import org.sgaa.article.mapper.ArticleLikeMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleRules;
import org.sgaa.article.rule.ArticleViewRules;
import org.sgaa.article.service.AdminArticleService;
import org.sgaa.article.service.ArticleContent;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.article.service.ArticleReactionService;
import org.sgaa.article.service.ArticleViewService;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.interaction.controller.ArticleCommentController;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.service.ArticleCommentService;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.moderation.mapper.SensitiveWordMapper;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.service.AdminCategoryService;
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
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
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
 * 第 05 步文章的接口级测试：真实走 SecurityConfig 两条过滤链、JwtAuthFilter、方法级 @PreAuthorize、
 * GlobalExceptionHandler，数据库为 H2（MySQL 模式）加载真实 V1 建表与 V2 预置分类，Redis 用内存替身。
 *
 * <p>覆盖任务单 docs/plan/05-articles.md 的三条验收：阅读去重与下架不可见、权限矩阵与计数一致、富文本双端清洗与图片可读。
 * 所有人名、标题、链接均为虚构。
 */
@SpringJUnitWebConfig(ArticleApiTest.TestConfig.class)
class ArticleApiTest {

    // 会员：1 认证、2 待审核、3 已驳回、4 已停用、5 认证（另一位，兼后台人员关联账号）
    private static final long APPROVED = 1;
    private static final long PENDING = 2;
    private static final long REJECTED = 3;
    private static final long DISABLED = 4;
    private static final long APPROVED_2 = 5;
    private static final Map<Long, String> MEMBER_STATUS = Map.of(APPROVED, "approved", PENDING, "pending",
            REJECTED, "rejected", DISABLED, "disabled", APPROVED_2, "approved");

    private static final List<String> TABLES = List.of("article", "article_like", "article_favorite", "category",
            "upload_file", "site_setting", "sys_operation_log", "sys_user", "comment", "member", "sensitive_word");

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
        ArticleController.class, AdminArticleController.class, ArticleCommentController.class})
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
        StringRedisTemplate stringRedisTemplate() {
            return mock(StringRedisTemplate.class);
        }

        @Bean
        RedisCounter redisCounter() {
            return mock(RedisCounter.class);
        }

        @Bean
        JdbcDataSource dataSource() {
            var db = new JdbcDataSource();
            db.setURL("jdbc:h2:mem:article_api_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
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
            for (Class<?> mapper : List.of(ArticleMapper.class, ArticleLikeMapper.class, ArticleFavoriteMapper.class,
                    ArticleCounterMapper.class, CategoryMapper.class, UploadFileMapper.class, SiteSettingMapper.class,
                    SysOperationLogMapper.class, SysUserMapper.class, CommentMapper.class, MemberMapper.class,
                    SensitiveWordMapper.class)) {
                config.addMapper(mapper);
            }
            return session;
        }

        @Bean
        Path uploadRoot() throws Exception {
            Path dir = Files.createTempDirectory("sgaa-article-api-");
            dir.toFile().deleteOnExit();
            return dir;
        }

        @Bean
        FileStorage fileStorage(Path uploadRoot) {
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(uploadRoot.toString(), "/uploads"), null));
        }

        @Bean
        ArticleContent articleContent(FileStorage storage) {
            return new ArticleContent(storage);
        }

        @Bean
        OperationLogService operationLogService(SqlSessionTemplate s, JsonMapper json) {
            return new OperationLogService(s.getMapper(SysOperationLogMapper.class), s.getMapper(SysUserMapper.class),
                    json);
        }

        @Bean
        ArticleQueryService articleQueryService(SqlSessionTemplate s, JsonMapper json, ArticleContent content) {
            return new ArticleQueryService(s.getMapper(ArticleMapper.class), s.getMapper(ArticleLikeMapper.class),
                    s.getMapper(ArticleFavoriteMapper.class), s.getMapper(CategoryMapper.class),
                    s.getMapper(UploadFileMapper.class), new SiteSettingService(s.getMapper(SiteSettingMapper.class), json),
                    content);
        }

        @Bean
        ArticleViewService articleViewService(ArticleQueryService query, SqlSessionTemplate s,
                StringRedisTemplate redis, RedisCounter counter) {
            return new ArticleViewService(query, s.getMapper(ArticleMapper.class),
                    s.getMapper(ArticleCounterMapper.class), redis, counter);
        }

        @Bean
        ArticleReactionService articleReactionService(ArticleQueryService query, SqlSessionTemplate s) {
            return new ArticleReactionService(query, s.getMapper(ArticleMapper.class),
                    s.getMapper(ArticleCounterMapper.class));
        }

        @Bean
        AdminArticleService adminArticleService(SqlSessionTemplate s, ArticleContent content, OperationLogService log) {
            return new AdminArticleService(s.getMapper(ArticleMapper.class), s.getMapper(CategoryMapper.class),
                    s.getMapper(UploadFileMapper.class),
                    new AdminCategoryService(s.getMapper(CategoryMapper.class), log, TestAuth.fixedClock()),
                    content, log, TestAuth.fixedClock());
        }

        @Bean
        ArticleCommentService articleCommentService(ArticleQueryService query, SqlSessionTemplate s,
                FileStorage storage) {
            return new ArticleCommentService(query, s.getMapper(ArticleCounterMapper.class),
                    s.getMapper(CommentMapper.class), s.getMapper(MemberMapper.class), s.getMapper(SysUserMapper.class),
                    new SensitiveWordService(s.getMapper(SensitiveWordMapper.class)),
                    new MemberAvatarResolver(s.getMapper(UploadFileMapper.class), storage));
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
    private StringRedisTemplate redis;
    @Autowired
    private RedisCounter redisCounter;
    @Autowired
    private Path uploadRoot;

    private MockMvc mvc;
    private JdbcTemplate jdbc;
    private long nextAdminId = 100;
    private final Map<String, String> redisStore = new ConcurrentHashMap<>();
    private final Map<String, Long> redisCounts = new ConcurrentHashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        reset(adminPrincipals, memberPrincipals, redis, redisCounter);
        redisStore.clear();
        redisCounts.clear();
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(inv -> redisStore.putIfAbsent(inv.getArgument(0), inv.getArgument(1)) == null);
        when(redisCounter.increment(anyString(), any(Duration.class)))
                .thenAnswer(inv -> redisCounts.merge(inv.getArgument(0), 1L, Long::sum));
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
                """, id, "user" + id, "校友" + id, "测试" + id, status));

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    // ------------------------------------------------------------ 验收 1：下架不可见、搜索

    @Test
    void everyoneBrowsesPublishedArticlesButNeverUnpublishedOnes() throws Exception {
        long rich = insertArticle("rich", "2026 校友返校日活动纪实", 1, "published", "2026-09-01 09:00:00");
        long wechat = insertArticle("wechat", "老校舍改造的城市更新笔记", 3, "published", "2026-09-02 09:00:00");
        long draft = insertArticle("rich", "【草稿】返校日筹备清单", 1, "unpublished", null);

        for (Long member : new Long[] {null, PENDING, REJECTED, DISABLED, APPROVED}) {
            perform(get("/api/articles"), member)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2))
                    .andExpect(jsonPath("$.data.records[0].id").value(wechat))
                    .andExpect(jsonPath("$.data.records[1].id").value(rich))
                    .andExpect(jsonPath("$.data.records[1].categoryName").value("会务公告"));
            perform(get("/api/articles/" + draft), member)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(40400));
            perform(get("/api/articles/" + rich), member).andExpect(status().isOk());
            perform(get("/api/articles/" + draft + "/comments"), member).andExpect(status().isNotFound());
        }
        perform(get("/api/articles").param("keyword", "返校"), null)
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(rich));
        perform(get("/api/articles").param("keyword", "筹备清单"), null)
                .andExpect(jsonPath("$.data.total").value(0));
        perform(get("/api/articles").param("categoryId", "3"), null)
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].type").value("wechat"));
        perform(get("/api/articles/999"), null).andExpect(status().isNotFound());
        perform(get("/api/articles/categories"), null)
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].name").value("会务公告"));

        // 关键词里的 % _ \ 按字面匹配，不能当通配符拉出全部文章
        long literal = insertArticle("rich", "满意度 100%_调查", 1, "published", "2026-09-03 09:00:00");
        for (String kw : List.of("%", "_", "0%_")) {
            perform(get("/api/articles").param("keyword", kw), null)
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.records[0].id").value(literal));
        }
        perform(get("/api/articles").param("keyword", "\\"), null).andExpect(jsonPath("$.data.total").value(0));
        String viewer = adminBearer("article:view");
        mvc.perform(api(get("/api/admin/articles")).param("keyword", "%").header("Authorization", viewer))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(literal));
        mvc.perform(api(get("/api/admin/articles")).param("keyword", "_").header("Authorization", viewer))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void unpublishingHidesTheArticleEverywhereAndRepublishKeepsFirstPublishTime() throws Exception {
        String admin = adminBearer("article:view", "article:edit", "article:publish");
        long id = createRich(admin, "返校日纪实", "<p>正文</p>");
        mvc.perform(api(post("/api/admin/articles/" + id + "/publish")).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("published"))
                .andExpect(jsonPath("$.data.publishedAt").value("2026-09-01T10:00:00"));
        perform(get("/api/articles/" + id), null).andExpect(status().isOk());

        mvc.perform(api(post("/api/admin/articles/" + id + "/unpublish")).header("Authorization", admin))
                .andExpect(jsonPath("$.data.status").value("unpublished"));
        perform(get("/api/articles/" + id), APPROVED).andExpect(status().isNotFound());
        perform(get("/api/articles"), APPROVED).andExpect(jsonPath("$.data.total").value(0));
        perform(post("/api/articles/" + id + "/view"), null).andExpect(status().isNotFound());
        perform(post("/api/articles/" + id + "/like"), APPROVED).andExpect(status().isNotFound());
        perform(post("/api/articles/" + id + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"还在吗\"}"), APPROVED).andExpect(status().isNotFound());

        jdbc.update("UPDATE article SET published_at = '2026-01-01 08:00:00' WHERE id = ?", id);
        mvc.perform(api(post("/api/admin/articles/" + id + "/publish")).header("Authorization", admin))
                .andExpect(jsonPath("$.data.publishedAt").value("2026-01-01T08:00:00"));
        assertEquals(List.of("create", "publish", "unpublish", "publish"), logActions());
    }

    // ------------------------------------------------------------ 验收 1：阅读量去重

    @Test
    void viewsAreCountedOncePerReader() throws Exception {
        long id = insertArticle("rich", "返校日纪实", 1, "published", "2026-09-01 09:00:00");
        String visitorA = "visitor-aaaaaaaaaaaaaaaa";
        String visitorB = "visitor-bbbbbbbbbbbbbbbb";

        view(id, APPROVED, null).andExpect(jsonPath("$.data.counted").value(true))
                .andExpect(jsonPath("$.data.viewCount").value(1));
        view(id, APPROVED, null).andExpect(jsonPath("$.data.counted").value(false))
                .andExpect(jsonPath("$.data.viewCount").value(1));
        view(id, APPROVED, visitorA).andExpect(jsonPath("$.data.counted").value(false)); // 会员换标签页也算同一人

        view(id, null, visitorA).andExpect(jsonPath("$.data.counted").value(true));
        view(id, null, visitorA).andExpect(jsonPath("$.data.counted").value(false)); // 刷新、返回再进
        view(id, null, visitorB).andExpect(jsonPath("$.data.counted").value(true)); // 新标签页
        view(id, null, null).andExpect(jsonPath("$.data.counted").value(true)); // 没有访问标识按 IP
        view(id, null, "bad").andExpect(jsonPath("$.data.counted").value(false)); // 非法标识同样按 IP
        view(id, APPROVED_2, null).andExpect(jsonPath("$.data.counted").value(true))
                .andExpect(jsonPath("$.data.viewCount").value(5));

        assertEquals(5, count("SELECT view_count FROM article WHERE id = ?", id));
        perform(get("/api/articles/" + id), null).andExpect(jsonPath("$.data.article.viewCount").value(5));
        assertTrue(redisStore.keySet().stream().allMatch(k -> k.startsWith("sgaa:article:view:" + id + ":")));
    }

    @Test
    void scriptedVisitorIdsFromOneIpAreCapped() throws Exception {
        long id = insertArticle("rich", "返校日纪实", 1, "published", "2026-09-01 09:00:00");
        for (int i = 0; i < ArticleViewRules.IP_LIMIT + 5; i++) {
            String visitor = "scripted-visitor-" + String.format("%04d", i);
            mvc.perform(api(post("/api/articles/" + id + "/view")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"visitorId\":\"" + visitor + "\"}")
                    .with(r -> {
                        r.setRemoteAddr("10.9.8.7");
                        return r;
                    })).andExpect(status().isOk());
        }
        assertEquals(ArticleViewRules.IP_LIMIT, count("SELECT view_count FROM article WHERE id = ?", id));
        // 另一 IP 的游客不受影响；会员不受 IP 限制
        view(id, null, "another-visitor-000001").andExpect(jsonPath("$.data.counted").value(true));
    }

    @Test
    void redisOutageSkipsCountingButStillServesTheArticle() throws Exception {
        long id = insertArticle("rich", "返校日纪实", 1, "published", "2026-09-01 09:00:00");
        when(redis.opsForValue().setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RedisConnectionFailureException("模拟 Redis 不可用"));
        view(id, APPROVED, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.counted").value(false))
                .andExpect(jsonPath("$.data.viewCount").value(0));
        perform(get("/api/articles/" + id), null).andExpect(status().isOk());
        assertEquals(0, count("SELECT view_count FROM article WHERE id = ?", id));

        // 连接池、序列化等非 DataAccessException 的运行时异常同样降级，不能变成 500
        when(redis.opsForValue().setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new IllegalStateException("模拟连接池已关闭"));
        view(id, APPROVED, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.counted").value(false))
                .andExpect(jsonPath("$.data.viewCount").value(0));
        assertEquals(0, count("SELECT view_count FROM article WHERE id = ?", id));
    }

    // ------------------------------------------------------------ 验收 2：权限矩阵与计数一致

    @Test
    void onlyApprovedMembersCanLikeFavoriteAndComment() throws Exception {
        long id = insertArticle("rich", "返校日纪实", 1, "published", "2026-09-01 09:00:00");
        Object[][] denied = {
            {null, 401, 40100}, {PENDING, 403, 40301}, {REJECTED, 403, 40301}, {DISABLED, 403, 40302}};
        for (Object[] row : denied) {
            Long member = (Long) row[0];
            int http = (int) row[1];
            int code = (int) row[2];
            for (MockHttpServletRequestBuilder request : List.of(
                    post("/api/articles/" + id + "/like"),
                    delete("/api/articles/" + id + "/like"),
                    post("/api/articles/" + id + "/favorite"),
                    delete("/api/articles/" + id + "/favorite"),
                    post("/api/articles/" + id + "/comments").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"content\":\"周末一起回母校走走\"}"),
                    get("/api/articles").param("favorites", "true"))) {
                perform(request, member)
                        .andExpect(status().is(http))
                        .andExpect(jsonPath("$.code").value(code));
            }
            // 浏览照常
            perform(get("/api/articles/" + id), member).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.viewer.liked").value(false));
        }
        assertEquals(0, count("SELECT like_count + favorite_count + comment_count FROM article WHERE id = ?", id));
        assertEquals(0, count("SELECT COUNT(*) FROM article_like"));
        assertEquals(0, count("SELECT COUNT(*) FROM article_favorite"));
        assertEquals(0, count("SELECT COUNT(*) FROM comment"));

        // 认证会员：点赞、收藏幂等，计数与关联表一致
        perform(post("/api/articles/" + id + "/like"), APPROVED).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(true)).andExpect(jsonPath("$.data.count").value(1));
        perform(post("/api/articles/" + id + "/like"), APPROVED).andExpect(jsonPath("$.data.count").value(1));
        perform(post("/api/articles/" + id + "/like"), APPROVED_2).andExpect(jsonPath("$.data.count").value(2));
        perform(post("/api/articles/" + id + "/favorite"), APPROVED).andExpect(jsonPath("$.data.count").value(1));
        perform(get("/api/articles/" + id), APPROVED)
                .andExpect(jsonPath("$.data.viewer.liked").value(true))
                .andExpect(jsonPath("$.data.viewer.favorited").value(true))
                .andExpect(jsonPath("$.data.article.likeCount").value(2))
                .andExpect(jsonPath("$.data.article.favoriteCount").value(1));
        perform(get("/api/articles/" + id), APPROVED_2)
                .andExpect(jsonPath("$.data.viewer.liked").value(true))
                .andExpect(jsonPath("$.data.viewer.favorited").value(false));
        perform(get("/api/articles").param("favorites", "true"), APPROVED)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        perform(get("/api/articles").param("favorites", "true"), APPROVED_2)
                .andExpect(jsonPath("$.data.total").value(0));

        perform(delete("/api/articles/" + id + "/like"), APPROVED).andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.count").value(1));
        perform(delete("/api/articles/" + id + "/like"), APPROVED).andExpect(jsonPath("$.data.count").value(1));
        perform(delete("/api/articles/" + id + "/favorite"), APPROVED).andExpect(jsonPath("$.data.count").value(0));
        assertEquals(1, count("SELECT like_count FROM article WHERE id = ?", id));
        assertEquals(1, count("SELECT COUNT(*) FROM article_like"));
        assertEquals(0, count("SELECT favorite_count FROM article WHERE id = ?", id));
    }

    @Test
    void commentsAreCheckedForSensitiveWordsAndOnlyPublicOnesAreListed() throws Exception {
        long id = insertArticle("rich", "返校日纪实", 1, "published", "2026-09-01 09:00:00");
        jdbc.update("INSERT INTO sensitive_word (word) VALUES ('刷单')");

        perform(comment(id, "周末有空一起 刷 单"), APPROVED)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("内容包含敏感词：刷单，请修改后再发布"));
        perform(comment(id, "   "), APPROVED).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("内容不能为空"));
        perform(comment(id, "长".repeat(501)), APPROVED).andExpect(status().isBadRequest());
        assertEquals(0, count("SELECT COUNT(*) FROM comment"));

        perform(comment(id, "<b>周末有空一起回母校走走</b>"), APPROVED).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("<b>周末有空一起回母校走走</b>"))
                .andExpect(jsonPath("$.data.authorName").value("校友1 · 2016 届"))
                .andExpect(jsonPath("$.data.mine").value(true))
                .andExpect(jsonPath("$.data.staff").value(false));
        assertEquals("approved|pending", jdbc.queryForObject(
                "SELECT CONCAT(status, '|', review_status) FROM comment", String.class));
        assertEquals(1, count("SELECT comment_count FROM article WHERE id = ?", id));

        // 后台人员以关联会员账号发言显示「管理员」；下架的评论不出现在列表里
        jdbc.update("INSERT INTO sys_user (username, password_hash, real_name, member_id) VALUES ('editor', 'x', '编辑', ?)",
                APPROVED_2);
        perform(comment(id, "欢迎各位校友回家"), APPROVED_2).andExpect(jsonPath("$.data.staff").value(true));
        jdbc.update("""
                INSERT INTO comment (target_type, target_id, member_id, content, status, review_status)
                VALUES ('article', ?, ?, '已被下架的评论', 'hidden', 'reviewed')
                """, id, APPROVED);
        perform(get("/api/articles/" + id + "/comments"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].content").value("欢迎各位校友回家"))
                .andExpect(jsonPath("$.data.records[0].mine").value(false))
                .andExpect(jsonPath("$.data.records[1].content").value("<b>周末有空一起回母校走走</b>"))
                .andExpect(content -> assertFalse(content.getResponse().getContentAsString().contains("已被下架")));
    }

    // ------------------------------------------------------------ 验收 3：富文本双端清洗、图片可读

    @Test
    void richTextIsSanitizedOnSaveAndOnOutputAndImagesStayReadable() throws Exception {
        String imagePath = "article_content/2026/09/" + "a".repeat(32) + ".png";
        Files.createDirectories(uploadRoot.resolve("article_content/2026/09"));
        Files.write(uploadRoot.resolve(imagePath), new byte[] {(byte) 0x89, 'P', 'N', 'G'});
        insertFile(imagePath, "article_content");
        long cover = insertFile("article_cover/2026/09/" + "c".repeat(32) + ".png", "article_cover");

        String dirty = """
                <h2 onclick="steal()">校友返校日</h2>
                <p style="color:red">欢迎回家<script>alert('x')</script></p>
                <img src="/uploads/%s" alt="合影" onerror="alert(2)">
                <img src="data:image/png;base64,AAAA">
                <a href="javascript:alert(3)">坏链接</a>
                <a href="https://example.org/">好链接</a>
                <iframe src="https://evil.example/"></iframe>
                """.formatted(imagePath);
        String admin = adminBearer("article:view", "article:edit", "article:publish");
        long id = createRich(admin, "返校日纪实", dirty, cover);

        String stored = jdbc.queryForObject("SELECT content_html FROM article WHERE id = ?", String.class, id);
        assertNotNull(stored);
        assertTrue(stored.contains("src=\"sgaa-file:" + imagePath + "\""), stored);
        for (String bad : List.of("<script", "alert", "onerror", "onclick", "style=", "data:", "javascript:", "iframe",
                "/uploads/")) {
            assertFalse(stored.contains(bad), "存储内容不应包含 " + bad + "：" + stored);
        }
        assertTrue(stored.contains("href=\"https://example.org/\"") && stored.contains("rel=\"noopener noreferrer\""), stored);

        mvc.perform(api(post("/api/admin/articles/" + id + "/publish")).header("Authorization", admin))
                .andExpect(status().isOk());
        String publicUrl = "/uploads/" + imagePath;
        perform(get("/api/articles/" + id), null)
                .andExpect(jsonPath("$.data.contentHtml").value(containsString("src=\"" + publicUrl + "\"")))
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("sgaa-file:"))))
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("<script"))))
                .andExpect(jsonPath("$.data.article.coverUrl").value("/uploads/article_cover/2026/09/" + "c".repeat(32) + ".png"));
        // 输出地址对应的文件确实存在（Nginx 把 /uploads/ 映射到这个目录）
        assertTrue(Files.exists(uploadRoot.resolve(publicUrl.substring("/uploads/".length()))));

        // 绕过保存直接写库的脏内容，输出前仍会被清洗
        jdbc.update("UPDATE article SET content_html = ? WHERE id = ?",
                "<p>正文</p><script>alert(1)</script><img src=\"x.png\" onerror=\"alert(2)\"><a href=\"javascript:void(0)\">x</a>", id);
        perform(get("/api/articles/" + id), null)
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("<script"))))
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("onerror"))))
                .andExpect(jsonPath("$.data.contentHtml").value(not(containsString("javascript:"))))
                .andExpect(jsonPath("$.data.contentHtml").value(containsString("<p>正文</p>")));

        // 后台预览与前台输出走同一套清洗
        mvc.perform(api(post("/api/admin/articles/preview")).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("contentHtml", dirty))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.html").value(containsString("src=\"" + publicUrl + "\"")))
                .andExpect(jsonPath("$.data.html").value(not(containsString("<script"))))
                .andExpect(jsonPath("$.data.html").value(not(containsString("onerror"))));
    }

    // ------------------------------------------------------------ 后台权限与校验

    @Test
    void adminActionsNeedTheirOwnPermissionAndAreLogged() throws Exception {
        String viewer = adminBearer("article:view");
        mvc.perform(api(get("/api/admin/articles")).header("Authorization", viewer)).andExpect(status().isOk());
        mvc.perform(api(post("/api/admin/articles")).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON).content(richBody("越权", "<p>x</p>", null)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40300));
        mvc.perform(api(post("/api/admin/articles/preview")).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contentHtml\":\"<p>x</p>\"}"))
                .andExpect(status().isForbidden());
        assertEquals(0, count("SELECT COUNT(*) FROM article"));

        String editor = adminBearer("article:view", "article:edit");
        long id = createRich(editor, "返校日纪实", "<p>正文</p>");
        mvc.perform(api(get("/api/admin/articles/" + id)).header("Authorization", editor))
                .andExpect(jsonPath("$.data.status").value("unpublished"))
                .andExpect(jsonPath("$.data.summary").value("正文"))
                .andExpect(jsonPath("$.data.readMinutes").value(1));
        for (String action : List.of("publish", "unpublish")) {
            mvc.perform(api(post("/api/admin/articles/" + id + "/" + action)).header("Authorization", editor))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(api(post("/api/admin/articles/" + id + "/pin")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pinned\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(api(put("/api/admin/articles/" + id)).header("Authorization", viewer)
                        .contentType(MediaType.APPLICATION_JSON).content(richBody("越权修改", "<p>x</p>", null)))
                .andExpect(status().isForbidden());
        assertEquals("unpublished|返校日纪实", jdbc.queryForObject(
                "SELECT CONCAT(status, '|', title) FROM article WHERE id = ?", String.class, id));
        assertFalse(jdbc.queryForObject("SELECT pinned FROM article WHERE id = ?", Boolean.class, id));

        String publisher = adminBearer("article:view", "article:publish");
        mvc.perform(api(post("/api/admin/articles/" + id + "/pin")).header("Authorization", publisher)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pinned\":true}"))
                .andExpect(jsonPath("$.data.pinned").value(true));
        mvc.perform(api(post("/api/admin/articles/" + id + "/publish")).header("Authorization", publisher))
                .andExpect(jsonPath("$.data.status").value("published"));
        mvc.perform(api(put("/api/admin/articles/" + id)).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content(richBody("返校日纪实（修订）", "<p>新正文</p>", null)))
                .andExpect(jsonPath("$.data.title").value("返校日纪实（修订）"))
                .andExpect(jsonPath("$.data.status").value("published"));
        assertEquals(List.of("create", "pin", "publish", "update"), logActions());
    }

    @Test
    void adminSaveValidatesTypeLinkCategoryAndCover() throws Exception {
        String editor = adminBearer("article:view", "article:edit");
        saveExpecting(editor, Map.of("type", "wechat", "title", "公众号文章", "categoryId", 3,
                "wechatUrl", "https://example.com/abc"), ArticleRules.WECHAT_URL_ERROR);
        saveExpecting(editor, Map.of("type", "rich", "title", "空正文", "categoryId", 1, "contentHtml",
                "<p><script>x</script></p>"), "请填写正文");
        saveExpecting(editor, Map.of("type", "rich", "title", "照片分类", "categoryId", 4, "contentHtml", "<p>x</p>"),
                "所选分类不存在，请重新选择");
        saveExpecting(editor, Map.of("type", "rich", "title", "无分类", "contentHtml", "<p>x</p>"), "请选择分类");
        long wrongCover = insertFile("photo/2026/09/" + "p".repeat(32) + ".png", "photo");
        saveExpecting(editor, Map.of("type", "rich", "title", "错封面", "categoryId", 1, "contentHtml", "<p>x</p>",
                "coverFileId", wrongCover), "封面图片不存在或用途不符，请重新上传");

        // 正文内联图片必须登记在 upload_file 且用途为 article_content，与封面校验对齐
        String photoPath = "photo/2026/09/" + "p".repeat(32) + ".png";
        saveExpecting(editor, Map.of("type", "rich", "title", "错用途正文图", "categoryId", 1,
                "contentHtml", "<p>x</p><img src=\"/uploads/" + photoPath + "\">"), AdminArticleService.CONTENT_IMAGE_ERROR);
        saveExpecting(editor, Map.of("type", "rich", "title", "未登记正文图", "categoryId", 1,
                "contentHtml", "<p>x</p><img src=\"/uploads/article_content/2026/09/" + "z".repeat(32) + ".png\">"),
                AdminArticleService.CONTENT_IMAGE_ERROR);
        String inline = "article_content/2026/09/" + "i".repeat(32) + ".png";
        insertFile(inline, "article_content");
        saveExpecting(editor, Map.of("type", "rich", "title", "混入错用途", "categoryId", 1, "contentHtml",
                "<img src=\"/uploads/" + inline + "\"><img src=\"/uploads/" + photoPath + "\">"),
                AdminArticleService.CONTENT_IMAGE_ERROR);
        mvc.perform(api(post("/api/admin/articles")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("type", "rich", "title", "正文图合规", "categoryId", 1,
                                "contentHtml", "<p>x</p><img src=\"/uploads/" + inline + "\"><img src=\"/uploads/" + inline + "\">"))))
                .andExpect(status().isOk());

        // 公众号文章：只保存链接，正文丢弃
        String wechatBody = json(Map.of("type", "wechat", "title", "老校舍改造笔记", "categoryId", 3,
                "summary", "建筑学校友的城市更新实践", "wechatUrl", " https://mp.weixin.qq.com/s/demo-article ",
                "contentHtml", "<p>不应保存</p>"));
        mvc.perform(api(post("/api/admin/articles")).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON).content(wechatBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.wechatUrl").value("https://mp.weixin.qq.com/s/demo-article"))
                .andExpect(jsonPath("$.data.contentHtml").doesNotExist());
        assertNull(jdbc.queryForObject("SELECT content_html FROM article WHERE type = 'wechat'", String.class));

        // 停用的分类不能新选，已经选了的文章照常保存
        long kept = insertArticle("rich", "旧文章", 2, "published", "2026-09-01 09:00:00");
        jdbc.update("UPDATE category SET status = 'disabled' WHERE id = 2");
        saveExpecting(editor, Map.of("type", "rich", "title", "新文章", "categoryId", 2, "contentHtml", "<p>x</p>"),
                "所选分类已停用，请选择其他分类");
        mvc.perform(api(put("/api/admin/articles/" + kept)).header("Authorization", editor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("type", "rich", "title", "旧文章（修订）", "categoryId", 2,
                                "contentHtml", "<p>修订</p>"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categoryName").value("活动纪实"));
        mvc.perform(api(get("/api/admin/articles/categories")).header("Authorization", editor))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[1].status").value("disabled"));
    }

    // ------------------------------------------------------------ 延伸阅读

    @Test
    void neighborsFollowPublishTimeAndRelatedPrefersSameCategory() throws Exception {
        long p1 = insertArticle("rich", "一月纪实", 1, "published", "2026-01-01 09:00:00");
        long p2 = insertArticle("wechat", "二月专访", 3, "published", "2026-02-01 09:00:00");
        insertArticle("rich", "二月草稿", 1, "unpublished", "2026-02-15 09:00:00");
        long p3 = insertArticle("rich", "三月公告", 1, "published", "2026-03-01 09:00:00");
        long p4 = insertArticle("rich", "四月活动", 2, "published", "2026-04-01 09:00:00");
        jdbc.update("UPDATE article SET view_count = 500 WHERE id = ?", p4);

        perform(get("/api/articles/" + p2), null)
                .andExpect(jsonPath("$.data.prev.id").value(p1))
                .andExpect(jsonPath("$.data.next.id").value(p3)) // 跳过未上架的草稿
                .andExpect(jsonPath("$.data.related.length()").value(3))
                .andExpect(jsonPath("$.data.related[0].id").value(p4)); // 没有同分类，按热度补足
        perform(get("/api/articles/" + p1), null)
                .andExpect(jsonPath("$.data.prev").doesNotExist())
                .andExpect(jsonPath("$.data.next.id").value(p2))
                .andExpect(jsonPath("$.data.related[0].id").value(p3)) // 同分类优先
                .andExpect(jsonPath("$.data.related[1].id").value(p4));
        perform(get("/api/articles/" + p4), null).andExpect(jsonPath("$.data.next").doesNotExist());
        perform(get("/api/articles/" + p2), null)
                .andExpect(jsonPath("$.data.wechatUrl").value("https://mp.weixin.qq.com/s/demo"))
                .andExpect(jsonPath("$.data.contentHtml").doesNotExist());
    }

    // ------------------------------------------------------------ 工具

    private ResultActions perform(MockHttpServletRequestBuilder request, Long memberId) throws Exception {
        if (memberId != null) {
            request.header("Authorization", "Bearer " + tokens.issue(TokenRealm.MEMBER, memberId).value());
        }
        return mvc.perform(api(request));
    }

    private ResultActions view(long id, Long memberId, String visitorId) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/articles/" + id + "/view");
        if (visitorId != null) {
            request.contentType(MediaType.APPLICATION_JSON).content("{\"visitorId\":\"" + visitorId + "\"}");
        }
        return perform(request, memberId).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder comment(long id, String content) {
        return post("/api/articles/" + id + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("content", content)));
    }

    /** 每次签发都用新的后台账号 id：权限每次请求现查，同一 id 会被后一次的权限覆盖。 */
    private String adminBearer(String... permissions) {
        long userId = nextAdminId++;
        AdminPrincipal principal = new AdminPrincipal(userId, "editor" + userId, "测试编辑", false, Set.of(permissions));
        when(adminPrincipals.load(userId)).thenReturn(Optional.of(principal));
        return "Bearer " + tokens.issue(TokenRealm.ADMIN, userId).value();
    }

    private long createRich(String bearer, String title, String html) throws Exception {
        return createRich(bearer, title, html, null);
    }

    private long createRich(String bearer, String title, String html, Long coverFileId) throws Exception {
        String body = mvc.perform(api(post("/api/admin/articles")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(richBody(title, html, coverFileId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("unpublished"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonMapper.builder().build().readTree(body).get("data").get("id").asLong();
    }

    private static String richBody(String title, String html, Long coverFileId) {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("type", "rich");
        body.put("title", title);
        body.put("categoryId", 1);
        body.put("authorName", "秘书处");
        body.put("contentHtml", html);
        body.put("coverFileId", coverFileId);
        return json(body);
    }

    private void saveExpecting(String bearer, Map<String, Object> body, String message) throws Exception {
        mvc.perform(api(post("/api/admin/articles")).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
    }

    private long insertArticle(String type, String title, long categoryId, String status, String publishedAt) {
        jdbc.update("""
                INSERT INTO article (type, title, summary, category_id, author_name, wechat_url, content_html, read_minutes,
                                     status, published_at)
                VALUES (?, ?, ?, ?, '秘书处', ?, ?, 1, ?, ?)
                """, type, title, title + "的摘要", categoryId,
                "wechat".equals(type) ? "https://mp.weixin.qq.com/s/demo" : null,
                "rich".equals(type) ? "<p>" + title + "</p>" : null, status,
                publishedAt == null ? null : LocalDateTime.parse(publishedAt.replace(' ', 'T')));
        return count("SELECT MAX(id) FROM article");
    }

    private long insertFile(String path, String bizType) {
        jdbc.update("""
                INSERT INTO upload_file (storage_type, path, thumb_path, original_name, mime_type, size_bytes, width, height, biz_type)
                VALUES ('local', ?, NULL, 'demo.png', 'image/png', 4, 1, 1, ?)
                """, path, bizType);
        return count("SELECT MAX(id) FROM upload_file");
    }

    private List<String> logActions() {
        return jdbc.queryForList("SELECT action FROM sys_operation_log WHERE module = 'article' ORDER BY id", String.class);
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static String json(Object value) {
        return JsonMapper.builder().build().writeValueAsString(value);
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
    }

    /** 从 V1 取建表语句，去掉 H2 不支持的写法：排序规则、JSON 类型、member 的生成列及其唯一索引。 */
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
