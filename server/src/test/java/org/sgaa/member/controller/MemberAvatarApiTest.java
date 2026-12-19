package org.sgaa.member.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleFavoriteMapper;
import org.sgaa.article.mapper.ArticleLikeMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.service.ArticleContent;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.login.LoginAttemptGuard;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.auth.web.RefreshCookies;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.common.file.LocalFileStorage;
import org.sgaa.common.file.StorageProperties;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.mapper.EventRegistrationMapper;
import org.sgaa.interaction.controller.ArticleCommentController;
import org.sgaa.interaction.controller.GuestbookController;
import org.sgaa.interaction.entity.Comment;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.mapper.GuestbookCounterMapper;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.service.ArticleCommentService;
import org.sgaa.interaction.service.GuestbookService;
import org.sgaa.member.entity.Member;
import org.sgaa.member.emailcode.EmailCodeService;
import org.sgaa.member.mapper.MemberCenterQueryMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberApplicationService;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.member.service.MemberAvatarService;
import org.sgaa.member.service.MemberCenterService;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.moderation.mapper.SensitiveWordMapper;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.service.AdminPrincipalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 会员头像上传、删除与全站展示接口集成测试：
 * 真实走 SecurityConfig + JwtAuthFilter + ImageUploadService + H2 数据库 + 本地临时目录存储。
 */
@SpringJUnitWebConfig(MemberAvatarApiTest.TestConfig.class)
class MemberAvatarApiTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class, RefreshCookies.class,
        MemberAvatarController.class, MemberAuthController.class, MemberCenterController.class,
        GuestbookController.class, ArticleCommentController.class})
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
            db.setURL("jdbc:h2:mem:member_avatar_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
            return db;
        }

        @Bean
        TransactionTemplate transactionTemplate(JdbcDataSource db) {
            return new TransactionTemplate(new DataSourceTransactionManager(db));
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
                    MemberMapper.class, MemberWechatMapper.class, MemberCenterQueryMapper.class,
                    UploadFileMapper.class, CategoryMapper.class, SiteSettingMapper.class,
                    ArticleMapper.class, ArticleLikeMapper.class, ArticleFavoriteMapper.class, ArticleCounterMapper.class,
                    EventMapper.class, EventRegistrationMapper.class,
                    GuestbookPostMapper.class, GuestbookCounterMapper.class, CommentMapper.class,
                    SensitiveWordMapper.class, SysUserMapper.class)) {
                config.addMapper(mapper);
            }
            return session;
        }

        @Bean
        MemberMapper memberMapper(SqlSessionTemplate s) {
            return s.getMapper(MemberMapper.class);
        }

        @Bean
        UploadFileMapper uploadFileMapper(SqlSessionTemplate s) {
            return spy(s.getMapper(UploadFileMapper.class));
        }

        @Bean
        Path uploadRoot() throws IOException {
            Path dir = Files.createTempDirectory("sgaa-member-avatar-");
            dir.toFile().deleteOnExit();
            return dir;
        }

        @Bean
        FileStorage fileStorage(Path uploadRoot) {
            return spy(new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(uploadRoot.toString(), "/uploads"), null)));
        }

        @Bean
        RedisCounter redisCounter() {
            return mock(RedisCounter.class);
        }

        @Bean
        ImageUploadService imageUploadService(FileStorage storage, UploadFileMapper files, TransactionTemplate tx) {
            return new ImageUploadService(storage, files, tx);
        }

        @Bean
        MemberAvatarResolver memberAvatarResolver(UploadFileMapper files, FileStorage storage) {
            return new MemberAvatarResolver(files, storage);
        }

        @Bean
        MemberAvatarService memberAvatarService(MemberMapper members, UploadFileMapper uploadFiles,
                FileStorage storage, ImageUploadService uploads, RedisCounter counter) {
            return new MemberAvatarService(members, uploadFiles, storage, uploads, counter, TestAuth.fixedClock());
        }

        @Bean
        MemberAuthService memberAuthService(MemberMapper members, SqlSessionTemplate s, PasswordEncoder encoder,
                MemberPrincipalService principalService, MemberAvatarResolver avatarResolver) {
            return new MemberAuthService(members, s.getMapper(MemberWechatMapper.class), encoder,
                    mock(CaptchaService.class), mock(EmailCodeService.class), mock(RedisCounter.class),
                    mock(LoginAttemptGuard.class), TestAuth.jwtTokenService(), mock(RefreshTokenService.class),
                    principalService, mock(NotificationService.class), avatarResolver, TestAuth.fixedClock());
        }

        @Bean
        MemberApplicationService memberApplicationService() {
            return mock(MemberApplicationService.class);
        }

        @Bean
        CaptchaService captchaService() {
            return mock(CaptchaService.class);
        }

        @Bean
        EmailCodeService emailCodeService() {
            return mock(EmailCodeService.class);
        }

        @Bean
        ArticleQueryService articleQueryService(SqlSessionTemplate s, FileStorage storage, JsonMapper json,
                UploadFileMapper uploadFiles) {
            return new ArticleQueryService(
                    s.getMapper(ArticleMapper.class),
                    s.getMapper(ArticleLikeMapper.class),
                    s.getMapper(ArticleFavoriteMapper.class),
                    s.getMapper(CategoryMapper.class),
                    uploadFiles,
                    new SiteSettingService(s.getMapper(SiteSettingMapper.class), json),
                    new ArticleContent(storage));
        }

        @Bean
        MemberCenterService memberCenterService(MemberMapper members, SqlSessionTemplate s,
                ArticleQueryService articleQuery, MemberAvatarResolver avatarResolver) {
            return new MemberCenterService(members, s.getMapper(MemberWechatMapper.class),
                    s.getMapper(MemberCenterQueryMapper.class), articleQuery, s.getMapper(ArticleMapper.class),
                    s.getMapper(GuestbookPostMapper.class), s.getMapper(CategoryMapper.class),
                    avatarResolver, TestAuth.fixedClock());
        }

        @Bean
        SensitiveWordService sensitiveWordService(SqlSessionTemplate s) {
            return new SensitiveWordService(s.getMapper(SensitiveWordMapper.class));
        }

        @Bean
        GuestbookService guestbookService(SqlSessionTemplate s, MemberMapper members,
                SensitiveWordService sensitiveWords, MemberAvatarResolver avatarResolver) {
            return new GuestbookService(s.getMapper(GuestbookPostMapper.class),
                    s.getMapper(GuestbookCounterMapper.class), s.getMapper(CommentMapper.class),
                    s.getMapper(CategoryMapper.class), members, s.getMapper(SysUserMapper.class),
                    sensitiveWords, avatarResolver);
        }

        @Bean
        ArticleCommentService articleCommentService(ArticleQueryService articleQuery, SqlSessionTemplate s,
                MemberMapper members, SensitiveWordService sensitiveWords, MemberAvatarResolver avatarResolver) {
            return new ArticleCommentService(articleQuery, s.getMapper(ArticleCounterMapper.class),
                    s.getMapper(CommentMapper.class), members, s.getMapper(SysUserMapper.class),
                    sensitiveWords, avatarResolver);
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcDataSource dataSource;
    @Autowired
    private JwtTokenService tokens;
    @Autowired
    private MemberPrincipalService memberPrincipals;
    @Autowired
    private MemberMapper members;
    @Autowired
    private UploadFileMapper uploadFiles;
    @Autowired
    private FileStorage fileStorage;
    @Autowired
    private RedisCounter redisCounter;
    @Autowired
    private Path uploadRoot;
    @Autowired
    private SqlSessionTemplate session;

    private MockMvc mvc;
    private Map<String, Long> rateCounts;
    private long aliceId;
    private long bobId;
    private long pendingId;
    private long disabledId;

    @BeforeEach
    void setUp() throws Exception {
        reset(memberPrincipals, uploadFiles, fileStorage, redisCounter);
        rateCounts = new HashMap<>();
        when(redisCounter.increment(anyString(), any(Duration.class))).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return rateCounts.merge(key, 1L, Long::sum);
        });
        var jdbc = new JdbcTemplate(dataSource);
        List<String> tables = List.of("member", "member_wechat", "upload_file", "category", "site_setting",
                "article", "article_like", "article_favorite", "event", "event_registration",
                "guestbook_post", "comment", "sensitive_word", "sys_user");
        for (String table : tables) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
        }
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : tables) {
            jdbc.execute(extractCreateTable(v1, table));
        }

        aliceId = insertMember("demo_alice", "远航", "林远航", 2016, "计算机科学", "alice@example.invalid", "approved");
        bobId = insertMember("demo_bob", "明月", "苏明月", 2019, "汉语言文学", "bob@example.invalid", "approved");
        pendingId = insertMember("demo_pending", "清风", "周清风", 2020, "电子信息", "pending@example.invalid", "pending");
        disabledId = insertMember("demo_disabled", "寒山", "陈寒山", 2015, "历史学", "disabled@example.invalid", "disabled");

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void authenticatedMemberCanUploadReplaceAndDeleteAvatarAndAuthMeAndProfileReturnAvatarUrl() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");

        // 初始未设置头像：/api/auth/me 与 /api/me/profile 均为 null
        mvc.perform(api(get("/api/auth/me")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));
        mvc.perform(api(get("/api/me/profile")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));

        // 上传 JPEG 头像（原图 .jpg，480px 缩略图 .png；接口应优先返回缩略图地址）
        MockMultipartFile jpgUpload = new MockMultipartFile("file", "avatar.jpg", "image/jpeg",
                picture("jpeg", 600, 600));
        String uploadResp = mvc.perform(api(multipart("/api/me/avatar").file(jpgUpload)).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.avatarFileId").isNumber())
                .andExpect(jsonPath("$.data.avatarUrl", startsWith("/uploads/avatar/")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        Member aliceAfter = members.selectById(aliceId);
        assertNotNull(aliceAfter.getAvatarFileId());
        long firstFileId = aliceAfter.getAvatarFileId();
        UploadFile firstFile = uploadFiles.selectById(firstFileId);
        assertNotNull(firstFile);
        assertEquals("avatar", firstFile.getBizType());
        assertEquals(aliceId, firstFile.getMemberId());
        assertNotNull(firstFile.getThumbPath());
        assertTrue(Files.exists(uploadRoot.resolve(firstFile.getPath())));
        assertTrue(Files.exists(uploadRoot.resolve(firstFile.getThumbPath())));
        String expectedThumbUrl = "/uploads/" + firstFile.getThumbPath();
        assertTrue(uploadResp.contains(expectedThumbUrl), "上传返回应优先使用 480px 缩略图地址");

        // /api/auth/me 与 /api/me/profile 均返回解析后的缩略图 avatarUrl
        mvc.perform(api(get("/api/auth/me")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(expectedThumbUrl));
        mvc.perform(api(get("/api/me/profile")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(expectedThumbUrl));

        // 更换 WebP 头像：更新为新文件 ID，同时 best-effort 清理旧头像存储文件与数据库记录
        byte[] webpBytes = Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvA4AAAAdQm872o/+BiOh/AAA=");
        MockMultipartFile webp = new MockMultipartFile("file", "avatar2.webp", "image/webp", webpBytes);
        mvc.perform(api(multipart("/api/me/avatar").file(webp)).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl", startsWith("/uploads/avatar/")));

        Member aliceReplaced = members.selectById(aliceId);
        assertNotNull(aliceReplaced.getAvatarFileId());
        long secondFileId = aliceReplaced.getAvatarFileId();
        assertNotEquals(firstFileId, secondFileId);
        assertNull(uploadFiles.selectById(firstFileId));
        assertFalse(Files.exists(uploadRoot.resolve(firstFile.getPath())));
        assertFalse(Files.exists(uploadRoot.resolve(firstFile.getThumbPath())));

        UploadFile secondFile = uploadFiles.selectById(secondFileId);
        assertNotNull(secondFile);
        assertTrue(Files.exists(uploadRoot.resolve(secondFile.getPath())));
        assertTrue(Files.exists(uploadRoot.resolve(secondFile.getThumbPath())));

        // 待审核会员（已登录且未停用）也可以上传头像
        String pendingBearer = bearerFor(pendingId, "pending");
        MockMultipartFile jpg = new MockMultipartFile("file", "me.jpg", "image/jpeg", picture("jpeg", 120, 120));
        mvc.perform(api(multipart("/api/me/avatar").file(jpg)).header("Authorization", pendingBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl", startsWith("/uploads/avatar/")));
        assertNotNull(members.selectById(pendingId).getAvatarFileId());

        // 删除恢复默认头像：置空 avatar_file_id 并清理旧头像存储文件与数据库记录
        mvc.perform(api(delete("/api/me/avatar")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarFileId").value(nullValue()))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));
        assertNull(members.selectById(aliceId).getAvatarFileId());
        assertNull(uploadFiles.selectById(secondFileId));
        assertFalse(Files.exists(uploadRoot.resolve(secondFile.getPath())));
        assertFalse(Files.exists(uploadRoot.resolve(secondFile.getThumbPath())));
        mvc.perform(api(get("/api/auth/me")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));
    }

    @Test
    void rejectsGuestWith401AndDisabledMemberWith40302() throws Exception {
        MockMultipartFile png = new MockMultipartFile("file", "avatar.png", "image/png", picture("png", 64, 64));

        // 未登录：401
        mvc.perform(api(multipart("/api/me/avatar").file(png)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mvc.perform(api(delete("/api/me/avatar")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        // 已停用：40302，且不落盘不改库
        String disabledBearer = bearerFor(disabledId, "disabled");
        mvc.perform(api(multipart("/api/me/avatar").file(png)).header("Authorization", disabledBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        mvc.perform(api(delete("/api/me/avatar")).header("Authorization", disabledBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        assertNull(members.selectById(disabledId).getAvatarFileId());
    }

    @Test
    void rejectsNonImageGifAndOversizedFiles() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");

        // 文本伪装 PNG
        MockMultipartFile fakePng = new MockMultipartFile("file", "fake.png", "image/png",
                "not a real png image".getBytes(StandardCharsets.UTF_8));
        mvc.perform(api(multipart("/api/me/avatar").file(fakePng)).header("Authorization", aliceBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        // SVG 不允许
        MockMultipartFile svg = new MockMultipartFile("file", "icon.svg", "image/svg+xml",
                "<svg xmlns='http://www.w3.org/2000/svg'></svg>".getBytes(StandardCharsets.UTF_8));
        mvc.perform(api(multipart("/api/me/avatar").file(svg)).header("Authorization", aliceBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        // GIF 不允许用于头像（仅允许 JPEG/PNG/WebP）
        MockMultipartFile gif = new MockMultipartFile("file", "anim.gif", "image/gif", picture("gif", 32, 32));
        mvc.perform(api(multipart("/api/me/avatar").file(gif)).header("Authorization", aliceBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        // 超过 5 MB 拒绝（40003 FILE_TOO_LARGE）
        byte[] over5Mb = new byte[5 * 1024 * 1024 + 1];
        MockMultipartFile huge = new MockMultipartFile("file", "huge.png", "image/png", over5Mb);
        mvc.perform(api(multipart("/api/me/avatar").file(huge)).header("Authorization", aliceBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));

        // 空文件拒绝
        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mvc.perform(api(multipart("/api/me/avatar").file(empty)).header("Authorization", aliceBearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000));

        assertNull(members.selectById(aliceId).getAvatarFileId());
    }

    @Test
    void guestbookAndArticleCommentsBatchResolveAuthorAvatarUrlWithoutNPlusOne() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");

        // 仅 Alice 上传头像，Bob 不设头像
        MockMultipartFile png = new MockMultipartFile("file", "alice.png", "image/png", picture("png", 80, 80));
        mvc.perform(api(multipart("/api/me/avatar").file(png)).header("Authorization", aliceBearer))
                .andExpect(status().isOk());
        UploadFile aliceFile = uploadFiles.selectById(members.selectById(aliceId).getAvatarFileId());
        String aliceUrl = "/uploads/" + aliceFile.getThumbPath();

        // 造留言板主留言（Alice）+ 回复（Bob、Alice）
        GuestbookPostMapper postMapper = session.getMapper(GuestbookPostMapper.class);
        CommentMapper commentMapper = session.getMapper(CommentMapper.class);
        ArticleMapper articleMapper = session.getMapper(ArticleMapper.class);

        GuestbookPost post = new GuestbookPost();
        post.setMemberId(aliceId);
        post.setContent("校友们好，期待返校重聚！");
        post.setStatus("approved");
        post.setReviewStatus("reviewed");
        post.setCommentCount(2);
        postMapper.insert(post);

        Comment replyBob = new Comment();
        replyBob.setTargetType("guestbook_post");
        replyBob.setTargetId(post.getId());
        replyBob.setMemberId(bobId);
        replyBob.setContent("一起返校！");
        replyBob.setStatus("approved");
        replyBob.setReviewStatus("reviewed");
        commentMapper.insert(replyBob);

        Comment replyAlice = new Comment();
        replyAlice.setTargetType("guestbook_post");
        replyAlice.setTargetId(post.getId());
        replyAlice.setMemberId(aliceId);
        replyAlice.setContent("不见不散！");
        replyAlice.setStatus("approved");
        replyAlice.setReviewStatus("reviewed");
        commentMapper.insert(replyAlice);

        reset(uploadFiles);
        mvc.perform(api(get("/api/guestbook")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].authorAvatarUrl").value(aliceUrl))
                .andExpect(jsonPath("$.data.records[0].comments[0].authorAvatarUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.records[0].comments[1].authorAvatarUrl").value(aliceUrl));
        // 批量 selectByIds 仅调用一次，杜绝 N+1
        verify(uploadFiles, times(1)).selectByIds(anyCollection());

        // 造文章与两条评论（Alice 与 Bob）
        Article article = new Article();
        article.setType("rich");
        article.setTitle("校园记忆");
        article.setSummary("摘要");
        article.setAuthorName("编辑部");
        article.setContentHtml("<p>正文</p>");
        article.setReadMinutes(2);
        article.setPinned(false);
        article.setStatus("published");
        article.setPublishedAt(LocalDateTime.now(TestAuth.fixedClock()).minusDays(1));
        article.setViewCount(1);
        article.setLikeCount(0);
        article.setFavoriteCount(0);
        article.setCommentCount(2);
        articleMapper.insert(article);

        Comment c1 = new Comment();
        c1.setTargetType("article");
        c1.setTargetId(article.getId());
        c1.setMemberId(bobId);
        c1.setContent("很棒的文章");
        c1.setStatus("approved");
        c1.setReviewStatus("reviewed");
        c1.setCreateTime(LocalDateTime.now(TestAuth.fixedClock()).minusMinutes(10));
        commentMapper.insert(c1);

        Comment c2 = new Comment();
        c2.setTargetType("article");
        c2.setTargetId(article.getId());
        c2.setMemberId(aliceId);
        c2.setContent("写得真好");
        c2.setStatus("approved");
        c2.setReviewStatus("reviewed");
        c2.setCreateTime(LocalDateTime.now(TestAuth.fixedClock()).minusMinutes(5));
        commentMapper.insert(c2);

        reset(uploadFiles);
        mvc.perform(api(get("/api/articles/" + article.getId() + "/comments")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].authorAvatarUrl").value(aliceUrl))
                .andExpect(jsonPath("$.data.records[1].authorAvatarUrl").value(nullValue()));
        verify(uploadFiles, times(1)).selectByIds(anyCollection());
    }

    @Test
    void fallsBackToOriginalPathWhenThumbMissingAndIgnoresNonAvatarFiles() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");

        // 1) avatar 记录缺少 thumbPath 时回退到原图 path
        UploadFile avatarNoThumb = new UploadFile();
        avatarNoThumb.setStorageType("local");
        avatarNoThumb.setBizType("avatar");
        avatarNoThumb.setMemberId(aliceId);
        avatarNoThumb.setPath("avatar/2026/12/legacy.jpg");
        avatarNoThumb.setThumbPath(null);
        avatarNoThumb.setOriginalName("legacy.jpg");
        avatarNoThumb.setMimeType("image/jpeg");
        avatarNoThumb.setSizeBytes(123L);
        uploadFiles.insert(avatarNoThumb);

        Member patch = new Member();
        patch.setId(aliceId);
        patch.setAvatarFileId(avatarNoThumb.getId());
        members.updateById(patch);

        mvc.perform(api(get("/api/auth/me")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value("/uploads/avatar/2026/12/legacy.jpg"));

        // 2) 非 avatar 用途（如 photo）的文件必须被忽略并返回 null，且后续更换头像不能误删该非 avatar 记录
        UploadFile photoFile = new UploadFile();
        photoFile.setStorageType("local");
        photoFile.setBizType("photo");
        photoFile.setPath("photo/2026/12/campus.jpg");
        photoFile.setThumbPath("photo/2026/12/campus_thumb.png");
        photoFile.setOriginalName("campus.jpg");
        photoFile.setMimeType("image/jpeg");
        photoFile.setSizeBytes(456L);
        uploadFiles.insert(photoFile);

        patch.setAvatarFileId(photoFile.getId());
        members.updateById(patch);

        mvc.perform(api(get("/api/auth/me")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));
        mvc.perform(api(get("/api/me/profile")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));

        MockMultipartFile png = new MockMultipartFile("file", "new.png", "image/png", picture("png", 80, 80));
        mvc.perform(api(multipart("/api/me/avatar").file(png)).header("Authorization", aliceBearer))
                .andExpect(status().isOk());
        assertNotNull(uploadFiles.selectById(photoFile.getId()), "非 avatar 用途文件不得被头像清理逻辑误删");
    }

    @Test
    void rateLimitsAvatarUploadsPerMember() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");
        String bobBearer = bearerFor(bobId, "approved");
        byte[] pngBytes = picture("png", 64, 64);

        for (int i = 0; i < 5; i++) {
            MockMultipartFile f = new MockMultipartFile("file", "a" + i + ".png", "image/png", pngBytes);
            mvc.perform(api(multipart("/api/me/avatar").file(f)).header("Authorization", aliceBearer))
                    .andExpect(status().isOk());
        }
        Long fifthFileId = members.selectById(aliceId).getAvatarFileId();
        assertNotNull(fifthFileId);

        // 第 6 次触发每分钟 5 次限流（429 / 42900），不更改头像
        MockMultipartFile sixth = new MockMultipartFile("file", "a6.png", "image/png", pngBytes);
        mvc.perform(api(multipart("/api/me/avatar").file(sixth)).header("Authorization", aliceBearer))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42900))
                .andExpect(jsonPath("$.message").value("更换头像过于频繁，请稍后再试"));
        assertEquals(fifthFileId, members.selectById(aliceId).getAvatarFileId());

        // 另一名会员不受 Alice 频控影响
        MockMultipartFile bobFile = new MockMultipartFile("file", "bob.png", "image/png", pngBytes);
        mvc.perform(api(multipart("/api/me/avatar").file(bobFile)).header("Authorization", bobBearer))
                .andExpect(status().isOk());
    }

    @Test
    void bestEffortCleanupFailureDoesNotBreakAvatarReplaceOrDelete() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");
        byte[] pngBytes = picture("png", 64, 64);

        mvc.perform(api(multipart("/api/me/avatar").file(
                        new MockMultipartFile("file", "v1.png", "image/png", pngBytes)))
                        .header("Authorization", aliceBearer))
                .andExpect(status().isOk());
        Long v1Id = members.selectById(aliceId).getAvatarFileId();
        assertNotNull(v1Id);

        // 模拟存储删除异常：替换与恢复默认主流程仍必须成功
        doThrow(new IOException("模拟对象存储删除超时")).when(fileStorage).delete(anyString());

        mvc.perform(api(multipart("/api/me/avatar").file(
                        new MockMultipartFile("file", "v2.png", "image/png", pngBytes)))
                        .header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarFileId").isNumber());
        Long v2Id = members.selectById(aliceId).getAvatarFileId();
        assertNotNull(v2Id);
        assertNotEquals(v1Id, v2Id);

        mvc.perform(api(delete("/api/me/avatar")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarFileId").value(nullValue()))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));
        assertNull(members.selectById(aliceId).getAvatarFileId());
    }

    private String bearerFor(long id, String status) {
        when(memberPrincipals.load(id)).thenReturn(Optional.of(new MemberPrincipal(id, status, false)));
        return "Bearer " + tokens.issue(TokenRealm.MEMBER, id).value();
    }

    private long insertMember(String username, String nickname, String realName, int gradYear, String major,
            String email, String status) {
        Member m = new Member();
        m.setUsername(username);
        m.setNickname(nickname);
        m.setRealName(realName);
        m.setGradYear(gradYear);
        m.setMajor(major);
        m.setEmail(email);
        m.setEmailVerifiedAt(LocalDateTime.now(TestAuth.fixedClock()).minusDays(5));
        m.setPasswordHash("{bcrypt}$2a$10$demo");
        m.setMustChangePassword(false);
        m.setStatus(status);
        m.setSubmittedAt(LocalDateTime.now(TestAuth.fixedClock()).minusDays(5));
        members.insert(m);
        return m.getId();
    }

    private static byte[] picture(String format, int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out));
        return out.toByteArray();
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
    }

    private static MockMultipartHttpServletRequestBuilder api(MockMultipartHttpServletRequestBuilder builder) {
        return (MockMultipartHttpServletRequestBuilder) builder.contextPath("/api");
    }

    private static String extractCreateTable(String sql, String table) {
        int start = sql.indexOf("CREATE TABLE " + table + " (");
        int end = sql.indexOf(" ENGINE", start);
        return sql.substring(start, end)
                .replace(" COLLATE utf8mb4_bin", "")
                .replace(" JSON ", " CLOB ")
                .replaceAll("(?s)\\s*email_verified_key\\b.*?COMMENT '[^']*',", "")
                .replaceAll("\\s*UNIQUE KEY uk_member_email_verified \\([^)]+\\),", "");
    }
}
