package org.sgaa.member.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.sgaa.article.entity.Article;
import org.sgaa.article.entity.ArticleFavorite;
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
import org.sgaa.event.entity.Event;
import org.sgaa.event.entity.EventRegistration;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.mapper.EventRegistrationMapper;
import org.sgaa.interaction.entity.Comment;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberCenterQueryMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.member.service.MemberCenterService;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.service.AdminPrincipalService;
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
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;

import tools.jackson.databind.json.JsonMapper;

/**
 * 个人中心接口集成测试（第 10 步验收标准 1）：
 * 真实走 SecurityConfig + JwtAuthFilter + @PreAuthorize + H2 数据库，验证两名虚构会员的数据完全隔离、
 * 直接提交姓名/毕业年份等只读字段被后端拒绝且数据库原值不变，以及游客/待审/驳回/停用角色的权限边界。
 */
@SpringJUnitWebConfig(MemberCenterApiTest.TestConfig.class)
class MemberCenterApiTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
        MemberCenterController.class})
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
            db.setURL("jdbc:h2:mem:me_center_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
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
            for (Class<?> mapper : List.of(
                    MemberMapper.class, MemberWechatMapper.class, MemberCenterQueryMapper.class,
                    ArticleMapper.class, ArticleLikeMapper.class, ArticleFavoriteMapper.class,
                    EventMapper.class, EventRegistrationMapper.class,
                    GuestbookPostMapper.class, CommentMapper.class,
                    CategoryMapper.class, UploadFileMapper.class, SiteSettingMapper.class)) {
                config.addMapper(mapper);
            }
            return session;
        }

        @Bean
        MemberMapper memberMapper(SqlSessionTemplate s) {
            return s.getMapper(MemberMapper.class);
        }

        @Bean
        MemberWechatMapper memberWechatMapper(SqlSessionTemplate s) {
            return s.getMapper(MemberWechatMapper.class);
        }

        @Bean
        MemberCenterQueryMapper memberCenterQueryMapper(SqlSessionTemplate s) {
            return s.getMapper(MemberCenterQueryMapper.class);
        }

        @Bean
        ArticleMapper articleMapper(SqlSessionTemplate s) {
            return s.getMapper(ArticleMapper.class);
        }

        @Bean
        ArticleFavoriteMapper articleFavoriteMapper(SqlSessionTemplate s) {
            return s.getMapper(ArticleFavoriteMapper.class);
        }

        @Bean
        EventMapper eventMapper(SqlSessionTemplate s) {
            return s.getMapper(EventMapper.class);
        }

        @Bean
        EventRegistrationMapper eventRegistrationMapper(SqlSessionTemplate s) {
            return s.getMapper(EventRegistrationMapper.class);
        }

        @Bean
        GuestbookPostMapper guestbookPostMapper(SqlSessionTemplate s) {
            return s.getMapper(GuestbookPostMapper.class);
        }

        @Bean
        CommentMapper commentMapper(SqlSessionTemplate s) {
            return s.getMapper(CommentMapper.class);
        }

        @Bean
        CategoryMapper categoryMapper(SqlSessionTemplate s) {
            return s.getMapper(CategoryMapper.class);
        }

        @Bean
        FileStorage fileStorage() throws Exception {
            Path dir = Files.createTempDirectory("sgaa-me-center-");
            dir.toFile().deleteOnExit();
            return new LocalFileStorage(new StorageProperties("local",
                    new StorageProperties.Local(dir.toString(), "/uploads"), null));
        }

        @Bean
        ArticleQueryService articleQueryService(SqlSessionTemplate s, FileStorage storage, JsonMapper json) {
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
        MemberAvatarResolver memberAvatarResolver(SqlSessionTemplate s, FileStorage storage) {
            return new MemberAvatarResolver(s.getMapper(UploadFileMapper.class), storage);
        }

        @Bean
        MemberCenterService memberCenterService(MemberMapper members, MemberWechatMapper wechats,
                MemberCenterQueryMapper queries, ArticleQueryService articleQuery, ArticleMapper articles,
                GuestbookPostMapper posts, CategoryMapper categories, MemberAvatarResolver avatarResolver) {
            return new MemberCenterService(members, wechats, queries, articleQuery, articles, posts, categories,
                    avatarResolver, TestAuth.fixedClock());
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
    private ArticleMapper articles;
    @Autowired
    private ArticleFavoriteMapper favorites;
    @Autowired
    private EventMapper events;
    @Autowired
    private EventRegistrationMapper registrations;
    @Autowired
    private GuestbookPostMapper posts;
    @Autowired
    private CommentMapper comments;

    private MockMvc mvc;
    private long aliceId;
    private long bobId;

    @BeforeEach
    void setUp() throws Exception {
        reset(memberPrincipals);
        var jdbc = new JdbcTemplate(dataSource);
        List<String> tables = List.of("member", "member_wechat", "category", "upload_file", "site_setting",
                "article", "article_like", "article_favorite", "event", "event_registration",
                "guestbook_post", "comment");
        for (String table : tables) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
        }
        String v1 = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : tables) {
            jdbc.execute(extractCreateTable(v1, table));
        }
        String v2 = new ClassPathResource("db/migration/V2__seed_base_data.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(extractInsert(v2, "INSERT INTO category"));
        jdbc.execute(extractInsert(v2, "INSERT INTO site_setting"));

        aliceId = insertMember("demo_alice", "远航", "林远航", 2016, "计算机科学", "13800001001",
                "alice@example.invalid", "approved", "热爱技术交流");
        bobId = insertMember("demo_bob", "明月", "苏明月", 2019, "汉语言文学", "13800001002",
                "bob@example.invalid", "approved", "文学社成员");

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void enforcesRoleMatrixForGuestAndNonApprovedMembers() throws Exception {
        // 游客：401
        for (String path : List.of("/api/me/summary", "/api/me/registrations", "/api/me/favorites",
                "/api/me/contents", "/api/me/profile")) {
            mvc.perform(api(get(path))).andExpect(status().isUnauthorized());
        }
        mvc.perform(api(put("/api/me/profile")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"major\":\"信息工程\"}"))
                .andExpect(status().isUnauthorized());

        // 待审核 / 已驳回：40301
        String pendingBearer = bearerFor(301L, "pending");
        mvc.perform(api(get("/api/me/summary")).header("Authorization", pendingBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mvc.perform(api(put("/api/me/profile")).header("Authorization", pendingBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"major\":\"信息工程\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        String rejectedBearer = bearerFor(302L, "rejected");
        mvc.perform(api(get("/api/me/registrations")).header("Authorization", rejectedBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        // 已停用：40302
        String disabledBearer = bearerFor(303L, "disabled");
        mvc.perform(api(get("/api/me/profile")).header("Authorization", disabledBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        mvc.perform(api(get("/api/me/contents")).header("Authorization", disabledBearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
    }

    @Test
    void isolatesRegistrationsFavoritesAndContentsBetweenTwoFictionalMembers() throws Exception {
        LocalDateTime now = LocalDateTime.now(TestAuth.fixedClock());
        long openEventId = insertEvent("校友秋季茶话会", "published", now.plusDays(2), now.plusDays(2).plusHours(3),
                now.plusDays(1), 50, 3);
        long endedEventId = insertEvent("往期返校日活动", "published", now.minusDays(5), now.minusDays(4),
                now.minusDays(6), 40, 2);
        long draftEventId = insertEvent("草稿未上架活动", "unpublished", now.plusDays(5), now.plusDays(6),
                now.plusDays(4), 30, 1);

        // Alice：1 条进行中报名（可取消）、1 条已结束报名（不可取消）、1 条已取消报名（不展示）、1 条草稿活动报名（不展示）
        insertRegistration(openEventId, aliceId, "林远航", "13800001001", 2, "confirmed", false, now.minusHours(1));
        insertRegistration(endedEventId, aliceId, "林远航", "13800001001", 1, "confirmed", false, now.minusDays(7));
        insertRegistration(draftEventId, aliceId, "林远航", "13800001001", 1, "confirmed", false, now.minusHours(2));
        // Bob：1 条已签到报名（不可取消）
        insertRegistration(openEventId, bobId, "苏明月", "13800001002", 1, "confirmed", true, now.minusMinutes(30));

        // 文章收藏：Alice 收藏 1 篇已上架 + 1 篇未上架（未上架不返回）；Bob 收藏另一篇已上架
        long pubArticleA = insertArticle("校友创新沙龙纪实", "published", now.minusDays(1));
        long pubArticleB = insertArticle("校园春日影像志", "published", now.minusDays(2));
        long draftArticle = insertArticle("未上架草稿文章", "unpublished", now.minusDays(3));
        insertFavorite(pubArticleA, aliceId, now.minusHours(2));
        insertFavorite(draftArticle, aliceId, now.minusHours(1));
        insertFavorite(pubArticleB, bobId, now.minusHours(1));

        // 留言与评论：Alice 有 1 条公开主留言、1 条对未上架文章的评论、1 条对 Bob 已下架主留言的回复
        long alicePostId = insertGuestbookPost(aliceId, "期待今年返校日重聚！", "approved", null, now.minusHours(5));
        long bobHiddenPostId = insertGuestbookPost(bobId, "Bob 的已下架隐私留言", "hidden", "广告内容", now.minusHours(4));
        insertComment("article", pubArticleA, aliceId, "写得很详实，感谢记录！", "approved", null, now.minusHours(3));
        insertComment("article", draftArticle, aliceId, "给草稿留的评论", "hidden", "文章已撤回", now.minusHours(2));
        insertComment("guestbook_post", bobHiddenPostId, aliceId, "回复 Bob 的一条留言", "approved", null, now.minusHours(1));
        insertComment("guestbook_post", alicePostId, bobId, "Bob 的回复", "approved", null, now.minusMinutes(20));

        // 验证 Alice 视角：只看到自己的数据
        String aliceBearer = bearerFor(aliceId, "approved");
        mvc.perform(api(get("/api/me/summary")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registrationCount").value(2))
                .andExpect(jsonPath("$.data.favoriteCount").value(1))
                .andExpect(jsonPath("$.data.contentCount").value(4));

        mvc.perform(api(get("/api/me/registrations")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].eventTitle").value("校友秋季茶话会"))
                .andExpect(jsonPath("$.data.records[0].attendees").value(2))
                .andExpect(jsonPath("$.data.records[0].canCancel").value(true))
                .andExpect(jsonPath("$.data.records[1].eventTitle").value("往期返校日活动"))
                .andExpect(jsonPath("$.data.records[1].canCancel").value(false));

        mvc.perform(api(get("/api/me/favorites")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("校友创新沙龙纪实"));

        mvc.perform(api(get("/api/me/contents")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(4))
                // 最新一条是对 Bob 已下架主留言的回复：不得泄露 Bob 留言原文
                .andExpect(jsonPath("$.data.records[0].kind").value("guestbook_comment"))
                .andExpect(jsonPath("$.data.records[0].targetTitle").value("所属留言已下架"))
                .andExpect(jsonPath("$.data.records[0].targetLink").doesNotExist())
                // 第二条是对未上架文章的已下架评论：不泄露草稿标题，保留本人下架原因
                .andExpect(jsonPath("$.data.records[1].kind").value("article_comment"))
                .andExpect(jsonPath("$.data.records[1].statusText").value("已下架"))
                .andExpect(jsonPath("$.data.records[1].hideReason").value("文章已撤回"))
                .andExpect(jsonPath("$.data.records[1].targetTitle").value("文章已下架"))
                .andExpect(jsonPath("$.data.records[1].targetLink").doesNotExist())
                // 第三条是公开文章评论
                .andExpect(jsonPath("$.data.records[2].targetTitle").value("校友创新沙龙纪实"))
                .andExpect(jsonPath("$.data.records[2].targetLink").value("/articles/" + pubArticleA))
                // 第四条是本人主留言
                .andExpect(jsonPath("$.data.records[3].kind").value("guestbook_post"))
                .andExpect(jsonPath("$.data.records[3].statusText").value("公开中"));

        // 验证 Bob 视角：只看到 Bob 的数据，且看不到 Alice 的记录
        String bobBearer = bearerFor(bobId, "approved");
        mvc.perform(api(get("/api/me/summary")).header("Authorization", bobBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registrationCount").value(1))
                .andExpect(jsonPath("$.data.favoriteCount").value(1))
                .andExpect(jsonPath("$.data.contentCount").value(2));

        mvc.perform(api(get("/api/me/registrations")).header("Authorization", bobBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].checkedIn").value(true))
                .andExpect(jsonPath("$.data.records[0].canCancel").value(false));

        mvc.perform(api(get("/api/me/favorites")).header("Authorization", bobBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("校园春日影像志"));
    }

    @Test
    void rejectsReadOnlyFieldModificationAndUpdatesOnlyEditableFieldsOfSelf() throws Exception {
        String aliceBearer = bearerFor(aliceId, "approved");

        mvc.perform(api(get("/api/me/profile")).header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("林远航"))
                .andExpect(jsonPath("$.data.gradYear").value(2016))
                .andExpect(jsonPath("$.data.major").value("计算机科学"));

        // 直接提交姓名 realName：后端拒绝
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"realName\":\"越权改名\",\"major\":\"软件工程\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("姓名与毕业年份只读，如需修改请联系秘书处"));

        // 直接提交毕业年份 gradYear：后端拒绝
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gradYear\":2022,\"major\":\"软件工程\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("姓名与毕业年份只读，如需修改请联系秘书处"));

        // 企图传递他人 id / status：后端拒绝
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + bobId + ",\"major\":\"软件工程\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"disabled\",\"major\":\"软件工程\"}"))
                .andExpect(status().isBadRequest());

        // 非法手机号：拒绝
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"远航同学\",\"major\":\"软件工程\",\"phone\":\"12345\",\"bio\":\"简介\"}"))
                .andExpect(status().isBadRequest());

        // 合法修改：仅更新 Alice 的可编辑字段，姓名、毕业年份及 Bob 资料保持不变
        mvc.perform(api(put("/api/me/profile")).header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"远航同学","major":"软件工程","phone":"13900001009","bio":"专注分布式系统与开源社区"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("林远航"))
                .andExpect(jsonPath("$.data.gradYear").value(2016))
                .andExpect(jsonPath("$.data.nickname").value("远航同学"))
                .andExpect(jsonPath("$.data.major").value("软件工程"))
                .andExpect(jsonPath("$.data.phone").value("13900001009"))
                .andExpect(jsonPath("$.data.bio").value("专注分布式系统与开源社区"));

        Member aliceAfter = members.selectById(aliceId);
        assertEquals("林远航", aliceAfter.getRealName());
        assertEquals(2016, aliceAfter.getGradYear());
        assertEquals("软件工程", aliceAfter.getMajor());
        assertEquals("13900001009", aliceAfter.getPhone());
        assertNull(aliceAfter.getUpdateUser());

        Member bobAfter = members.selectById(bobId);
        assertEquals("苏明月", bobAfter.getRealName());
        assertEquals("汉语言文学", bobAfter.getMajor());
    }

    private String bearerFor(long id, String status) {
        when(memberPrincipals.load(id)).thenReturn(Optional.of(new MemberPrincipal(id, status, false)));
        return "Bearer " + tokens.issue(TokenRealm.MEMBER, id).value();
    }

    private long insertMember(String username, String nickname, String realName, int gradYear, String major,
            String phone, String email, String status, String bio) {
        Member m = new Member();
        m.setUsername(username);
        m.setNickname(nickname);
        m.setRealName(realName);
        m.setGradYear(gradYear);
        m.setMajor(major);
        m.setPhone(phone);
        m.setEmail(email);
        m.setEmailVerifiedAt(LocalDateTime.now(TestAuth.fixedClock()).minusDays(10));
        m.setBio(bio);
        m.setPasswordHash("{bcrypt}$2a$10$demo");
        m.setMustChangePassword(false);
        m.setStatus(status);
        m.setSubmittedAt(LocalDateTime.now(TestAuth.fixedClock()).minusDays(10));
        members.insert(m);
        return m.getId();
    }

    private long insertEvent(String title, String status, LocalDateTime start, LocalDateTime end,
            LocalDateTime deadline, int capacity, int registered) {
        Event e = new Event();
        e.setTitle(title);
        e.setLocation("校友之家");
        e.setSummary("示例活动摘要");
        e.setContentHtml("<p>活动详情</p>");
        e.setStartTime(start);
        e.setEndTime(end);
        e.setRegDeadline(deadline);
        e.setCapacity(capacity);
        e.setRegisteredCount(registered);
        e.setShowInBanner(false);
        e.setStatus(status);
        events.insert(e);
        return e.getId();
    }

    private void insertRegistration(long eventId, long memberId, String name, String phone, int attendees,
            String status, boolean checkedIn, LocalDateTime createdAt) {
        EventRegistration r = new EventRegistration();
        r.setEventId(eventId);
        r.setMemberId(memberId);
        r.setName(name);
        r.setPhone(phone);
        r.setAttendees(attendees);
        r.setStatus(status);
        r.setCheckedIn(checkedIn);
        r.setCreateTime(createdAt);
        registrations.insert(r);
    }

    private long insertArticle(String title, String status, LocalDateTime publishedAt) {
        Article a = new Article();
        a.setType("rich");
        a.setTitle(title);
        a.setSummary("文章摘要");
        a.setAuthorName("校友会编辑部");
        a.setContentHtml("<p>文章正文</p>");
        a.setReadMinutes(3);
        a.setPinned(false);
        a.setStatus(status);
        a.setPublishedAt(publishedAt);
        a.setViewCount(10);
        a.setLikeCount(1);
        a.setFavoriteCount(1);
        a.setCommentCount(0);
        articles.insert(a);
        return a.getId();
    }

    private void insertFavorite(long articleId, long memberId, LocalDateTime createdAt) {
        ArticleFavorite f = new ArticleFavorite();
        f.setArticleId(articleId);
        f.setMemberId(memberId);
        f.setCreateTime(createdAt);
        favorites.insert(f);
    }

    private long insertGuestbookPost(long memberId, String content, String status, String hideReason,
            LocalDateTime createdAt) {
        GuestbookPost p = new GuestbookPost();
        p.setMemberId(memberId);
        p.setContent(content);
        p.setStatus(status);
        p.setReviewStatus("reviewed");
        p.setHideReason(hideReason);
        p.setCommentCount(0);
        p.setCreateTime(createdAt);
        posts.insert(p);
        return p.getId();
    }

    private void insertComment(String targetType, long targetId, long memberId, String content, String status,
            String hideReason, LocalDateTime createdAt) {
        Comment c = new Comment();
        c.setTargetType(targetType);
        c.setTargetId(targetId);
        c.setMemberId(memberId);
        c.setContent(content);
        c.setStatus(status);
        c.setReviewStatus("reviewed");
        c.setHideReason(hideReason);
        c.setCreateTime(createdAt);
        comments.insert(c);
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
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

    private static String extractInsert(String sql, String prefix) {
        int start = sql.indexOf(prefix);
        int end = sql.indexOf(";\n", start);
        if (end < 0) {
            end = sql.indexOf(";", start);
        }
        return sql.substring(start, end);
    }
}
