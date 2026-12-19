package org.sgaa.site.controller;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.apache.ibatis.session.SqlSessionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.sgaa.article.service.ArticleContent;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.file.FileStorage;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.event.service.EventQueryService;
import org.sgaa.interaction.service.GuestbookService;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.photo.service.PhotoService;
import org.sgaa.site.service.HomeService;
import org.sgaa.site.service.HomeStatsCache;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.service.AdminPrincipalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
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
 * 第 08 步首页聚合接口（GET /api/home）集成测试：走真实 JWT 过滤链、MyBatis-Plus 与 H2（MySQL 模式）。
 * 验证游客与四种会员状态卡片、轮播开关与报名中过滤、全站公告隔离、隐藏/未上架内容不返回、热度排序及统计开关。
 */
@SpringJUnitWebConfig(HomeApiTest.Config.class)
class HomeApiTest {

    @Configuration
    @EnableWebMvc
    @EnableTransactionManagement
    @MapperScan({"org.sgaa.site.mapper", "org.sgaa.article.mapper", "org.sgaa.photo.mapper",
            "org.sgaa.event.mapper", "org.sgaa.interaction.mapper", "org.sgaa.member.mapper",
            "org.sgaa.notify.mapper", "org.sgaa.system.mapper", "org.sgaa.moderation.mapper"})
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
            HomeController.class, HomeService.class, HomeStatsCache.class, SiteSettingService.class,
            ArticleQueryService.class, ArticleContent.class, PhotoService.class,
            EventQueryService.class, GuestbookService.class, SensitiveWordService.class, MemberAvatarResolver.class})
    static class Config {
        @Bean Clock clock() { return TestAuth.fixedClock(); }
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean AuthProperties authProperties() { return TestAuth.properties(); }
        @Bean JwtTokenService tokens() { return TestAuth.jwtTokenService(); }
        @Bean AdminPrincipalService admins() { return mock(AdminPrincipalService.class); }
        @Bean MemberPrincipalService members() { return mock(MemberPrincipalService.class); }

        @Bean
        FileStorage storage() {
            FileStorage s = mock(FileStorage.class);
            when(s.publicUrl(org.mockito.ArgumentMatchers.anyString())).thenAnswer(i -> "/files/" + i.getArgument(0));
            return s;
        }

        @Bean
        JdbcDataSource db() {
            var db = new JdbcDataSource();
            db.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
            return db;
        }

        @Bean
        DataSourceTransactionManager transactions(JdbcDataSource db) {
            return new DataSourceTransactionManager(db);
        }

        @Bean
        SqlSessionFactory factory(JdbcDataSource db) throws Exception {
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(db);
            factory.setConfiguration(new MybatisConfiguration());
            factory.setGlobalConfig(new GlobalConfig().setMetaObjectHandler(new AuditFieldHandler()));
            var interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.H2));
            factory.setPlugins(interceptor);
            return factory.getObject();
        }
    }

    // TestAuth.fixedClock() 为 2026-09-01 09:00:00（北京时间）
    private static final String HOME = "/api/home";

    @Autowired WebApplicationContext context;
    @Autowired JdbcDataSource db;
    @Autowired JwtTokenService tokens;
    @Autowired MemberPrincipalService memberPrincipals;
    private JdbcTemplate jdbc;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        jdbc = new JdbcTemplate(db);
        String sql = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        List<String> tables = List.of(
                "site_setting", "category", "upload_file", "member", "sys_user",
                "article", "article_like", "article_favorite",
                "photo", "event", "event_registration", "event_photo", "event_article",
                "guestbook_post", "comment", "sensitive_word", "notification");
        for (String table : tables) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
            int start = sql.indexOf("CREATE TABLE " + table + " (");
            String ddl = sql.substring(start, sql.indexOf(" ENGINE", start))
                    .replace(" COLLATE utf8mb4_bin", "")
                    .replace(" JSON ", " CLOB ");
            if ("member".equals(table)) {
                ddl = ddl.replaceAll("(?s)email_verified_key\\s+VARCHAR\\(128\\)\\s+GENERATED ALWAYS AS.*?COMMENT '[^']*',", "")
                        .replace("UNIQUE KEY uk_member_email_verified (email_verified_key),", "");
            }
            jdbc.execute(ddl);
        }

        when(memberPrincipals.load(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            String status = jdbc.query("SELECT status FROM member WHERE id = ?",
                    (rs, rowNum) -> rs.getString("status"), id).stream().findFirst().orElse(null);
            return status == null ? Optional.empty() : Optional.of(new MemberPrincipal(id, status, false));
        });

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void guestHomeFiltersHiddenContentAndAggregatesAllModules() throws Exception {
        seedRichDemoData();

        request(0)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.profile.siteName").value("SGAA 校友会"))
                .andExpect(jsonPath("$.data.profile.slogan").value("北江由此出发，欢迎回家"))
                .andExpect(jsonPath("$.data.profile.showStats").value(true))
                .andExpect(jsonPath("$.data.viewerStatus.role").value("guest"))
                .andExpect(jsonPath("$.data.viewerStatus.rejectReason").doesNotExist())

                // 轮播：仅返回 showInBanner=1 且报名中的 1 场活动（下架/截止/满额/结束/未勾选均不返回）
                .andExpect(jsonPath("$.data.banner.enabled").value(true))
                .andExpect(jsonPath("$.data.banner.style").value("ticker"))
                .andExpect(jsonPath("$.data.banner.autoplaySeconds").value(5))
                .andExpect(jsonPath("$.data.banner.defaultCoverUrl").value("/files/site/banner.jpg"))
                .andExpect(jsonPath("$.data.banner.items", hasSize(1)))
                .andExpect(jsonPath("$.data.banner.items[0].title").value("秋季返校交流会"))
                .andExpect(jsonPath("$.data.banner.items[0].bannerNotice").value("名额火热报名中"))
                .andExpect(jsonPath("$.data.banner.items[0].coverUrl").value("/files/events/autumn.jpg"))

                // 全站公告：仅 audience='all'，不混入 member 或 admin 通知
                .andExpect(jsonPath("$.data.announcements", hasSize(1)))
                .andExpect(jsonPath("$.data.announcements[0].title").value("校友会年度大会公告"))

                // 置顶文章：只取已上架置顶，忽略未上架置顶
                .andExpect(jsonPath("$.data.pinnedArticle.title").value("置顶上架纪实"))

                // 文章列表：只含 5 篇已上架，不含未上架草稿
                .andExpect(jsonPath("$.data.articleTotal").value(5))
                .andExpect(jsonPath("$.data.articles", hasSize(5)))
                .andExpect(jsonPath("$.data.articles[*].title", not(hasItem("未上架置顶草稿"))))

                // 热门文章：最多 4 篇，按热度分（阅读*1+赞*5+藏*8+评*10）降序，同分按发布时间较新在前
                .andExpect(jsonPath("$.data.hotArticles", hasSize(4)))
                .andExpect(jsonPath("$.data.hotArticles[0].article.title").value("热门第一篇"))
                .andExpect(jsonPath("$.data.hotArticles[0].hotScore").value(280))
                .andExpect(jsonPath("$.data.hotArticles[1].article.title").value("同分较新篇"))
                .andExpect(jsonPath("$.data.hotArticles[1].hotScore").value(100))
                .andExpect(jsonPath("$.data.hotArticles[2].article.title").value("同分较旧篇"))
                .andExpect(jsonPath("$.data.hotArticles[2].hotScore").value(100))

                // 近期活动：只返回未结束的公开活动（含已截止/已满额但不含已结束与未上架）
                .andExpect(jsonPath("$.data.upcomingEvents", hasSize(4)))
                .andExpect(jsonPath("$.data.upcomingEvents[*].title", not(hasItem("未上架活动"))))
                .andExpect(jsonPath("$.data.upcomingEvents[*].title", not(hasItem("往期已结束活动"))))

                // 照片精选：最多 4 张，仅上架，按 sort 升序
                .andExpect(jsonPath("$.data.featuredPhotos", hasSize(4)))
                .andExpect(jsonPath("$.data.featuredPhotos[0].title").value("丹霞晨曦"))
                .andExpect(jsonPath("$.data.featuredPhotos[*].title", not(hasItem("未上架照片"))))

                // 留言摘录：仅公开 approved，不含 hidden
                .andExpect(jsonPath("$.data.latestGuestbook", hasSize(1)))
                .andExpect(jsonPath("$.data.latestGuestbook[0].content").value("祝母校越办越好"))
                .andExpect(jsonPath("$.data.latestGuestbook[0].authorName").value("明远 · 2016 届"))

                // 统计：只统计 approved 会员、published 照片、published 文章、approved 留言
                .andExpect(jsonPath("$.data.stats.approvedMembers").value(1))
                .andExpect(jsonPath("$.data.stats.publishedPhotos").value(5))
                .andExpect(jsonPath("$.data.stats.publishedArticles").value(5))
                .andExpect(jsonPath("$.data.stats.approvedGuestbookPosts").value(1));
    }

    @Test
    void switchesHideStatsAndBannerItemsImmediately() throws Exception {
        seedRichDemoData();
        jdbc.update("""
                UPDATE site_setting SET setting_value =
                '{"siteName":"SGAA 校友会","slogan":"口号","intro":"简介","secretaryEmail":"sec@example.invalid","reviewEtaText":"1 天内","showStats":false}'
                WHERE setting_key = 'site.profile'
                """);
        jdbc.update("""
                UPDATE site_setting SET setting_value =
                '{"enabled":false,"style":"banner","autoplaySeconds":6,"headlinePrefix":"活动","bannerFileId":1}'
                WHERE setting_key = 'home.banner'
                """);

        request(0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.showStats").value(false))
                .andExpect(jsonPath("$.data.stats").value(nullValue()))
                .andExpect(jsonPath("$.data.banner.enabled").value(false))
                .andExpect(jsonPath("$.data.banner.style").value("banner"))
                .andExpect(jsonPath("$.data.banner.items", hasSize(0)));
    }

    @Test
    void viewerStatusCardMatchesEachMemberRole() throws Exception {
        seedRichDemoData();

        // 1: approved
        request(1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewerStatus.role").value("approved"))
                .andExpect(jsonPath("$.data.viewerStatus.displayName").value("明远 · 2016 届"))
                .andExpect(jsonPath("$.data.viewerStatus.rejectReason").value(nullValue()))
                .andExpect(jsonPath("$.data.viewerStatus.reviewEtaText").value(nullValue()))
                .andExpect(jsonPath("$.data.viewerStatus.secretaryEmail").value(nullValue()));

        // 2: pending
        request(2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewerStatus.role").value("pending"))
                .andExpect(jsonPath("$.data.viewerStatus.displayName").value("晓晴 · 2019 届"))
                .andExpect(jsonPath("$.data.viewerStatus.submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.viewerStatus.reviewEtaText").value("2 个工作日内完成审核"))
                .andExpect(jsonPath("$.data.viewerStatus.rejectReason").value(nullValue()))
                .andExpect(jsonPath("$.data.viewerStatus.secretaryEmail").value(nullValue()));

        // 3: rejected
        request(3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewerStatus.role").value("rejected"))
                .andExpect(jsonPath("$.data.viewerStatus.displayName").value("一凡 · 2020 届"))
                .andExpect(jsonPath("$.data.viewerStatus.rejectReason").value("请补充学号或推荐人"))
                .andExpect(jsonPath("$.data.viewerStatus.reviewEtaText").value(nullValue()))
                .andExpect(jsonPath("$.data.viewerStatus.secretaryEmail").value(nullValue()));

        // 4: disabled
        request(4)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewerStatus.role").value("disabled"))
                .andExpect(jsonPath("$.data.viewerStatus.displayName").value("海峰 · 2013 届"))
                .andExpect(jsonPath("$.data.viewerStatus.secretaryEmail").value("secretary@example.invalid"))
                .andExpect(jsonPath("$.data.viewerStatus.rejectReason").value(nullValue()))
                .andExpect(jsonPath("$.data.viewerStatus.submittedAt").value(nullValue()));
    }

    @Test
    void emptyDatabaseReturnsCleanEmptyHome() throws Exception {
        request(0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.siteName").value("SGAA 校友会"))
                .andExpect(jsonPath("$.data.viewerStatus.role").value("guest"))
                .andExpect(jsonPath("$.data.banner.items", hasSize(0)))
                .andExpect(jsonPath("$.data.announcements", hasSize(0)))
                .andExpect(jsonPath("$.data.pinnedArticle").value(nullValue()))
                .andExpect(jsonPath("$.data.articles", hasSize(0)))
                .andExpect(jsonPath("$.data.hotArticles", hasSize(0)))
                .andExpect(jsonPath("$.data.upcomingEvents", hasSize(0)))
                .andExpect(jsonPath("$.data.featuredPhotos", hasSize(0)))
                .andExpect(jsonPath("$.data.latestGuestbook", hasSize(0)))
                .andExpect(jsonPath("$.data.stats.approvedMembers").value(0));
    }

    private ResultActions request(long memberId) throws Exception {
        MockHttpServletRequestBuilder req = get(HOME).contextPath("/api");
        if (memberId > 0) {
            req.header("Authorization", "Bearer " + tokens.issue(TokenRealm.MEMBER, memberId).value());
        }
        return mvc.perform(req);
    }

    private void seedRichDemoData() {
        jdbc.update("""
                INSERT INTO upload_file(id,storage_type,path,thumb_path,mime_type,size_bytes,width,height,biz_type) VALUES
                (1,'local','site/banner.jpg','site/banner_t.jpg','image/jpeg',1024,1200,480,'site'),
                (2,'local','events/autumn.jpg','events/autumn_t.jpg','image/jpeg',1024,1200,675,'event_cover'),
                (3,'local','photos/p1.jpg','photos/p1_t.jpg','image/jpeg',1024,1200,900,'photo')
                """);

        jdbc.update("""
                INSERT INTO site_setting(setting_key, setting_value) VALUES
                ('site.profile', '{"siteName":"SGAA 校友会","slogan":"北江由此出发，欢迎回家","intro":"连接历届校友，共筑温暖家园","secretaryEmail":"secretary@example.invalid","reviewEtaText":"2 个工作日内完成审核","showStats":true}'),
                ('home.banner', '{"enabled":true,"style":"ticker","autoplaySeconds":5,"headlinePrefix":"活动快讯","bannerFileId":1}')
                """);

        jdbc.update("""
                INSERT INTO category(id,scope,name,sort,status) VALUES
                (1,'article','会务公告',10,'enabled'),
                (2,'article','校友专访',20,'enabled'),
                (3,'photo','返校聚会',10,'enabled'),
                (4,'event','城市茶话',10,'enabled'),
                (5,'guestbook','校友问候',10,'enabled')
                """);

        jdbc.update("""
                INSERT INTO member(id,username,nickname,real_name,grad_year,major,password_hash,status,reject_reason,submitted_at) VALUES
                (1,'approved1','明远','张明远',2016,'计算机科学','{bcrypt}x','approved',NULL,'2026-08-01 10:00:00'),
                (2,'pending1','晓晴','林晓晴',2019,'新闻传播','{bcrypt}x','pending',NULL,'2026-08-29 14:30:00'),
                (3,'rejected1','一凡','孙一凡',2020,'金融学','{bcrypt}x','rejected','请补充学号或推荐人','2026-08-28 09:00:00'),
                (4,'disabled1','海峰','吴海峰',2013,'市场营销','{bcrypt}x','disabled','历史备注不应外泄','2026-08-10 08:00:00')
                """);

        // 通知：1 条全站公告 + 1 条会员私有 + 1 条后台通知
        jdbc.update("""
                INSERT INTO notification(type,audience,target_member_id,required_permission,title,content,link,create_time) VALUES
                ('announcement','all',NULL,NULL,'校友会年度大会公告','欢迎各位校友踊跃参与年度交流大会。','/events','2026-09-01 08:00:00'),
                ('member.approved','member',1,NULL,'私有个人通知','不应出现在首页全站公告中',NULL,'2026-09-01 08:10:00'),
                ('member.applied','admin',NULL,'member:audit','后台审核通知','不应出现在首页全站公告中',NULL,'2026-09-01 08:20:00')
                """);

        // 文章：5 篇已上架 + 1 篇未上架置顶草稿
        jdbc.update("""
                INSERT INTO article(type,title,summary,category_id,author_name,pinned,status,published_at,view_count,like_count,favorite_count,comment_count) VALUES
                ('rich','置顶上架纪实','置顶摘要',1,'秘书处',1,'published','2026-08-30 10:00:00',20,2,1,1),
                ('rich','热门第一篇','高热摘要',2,'编委会',0,'published','2026-08-25 10:00:00',100,10,5,9),
                ('wechat','同分较旧篇','旧篇摘要',1,'秘书处',0,'published','2026-08-20 10:00:00',100,0,0,0),
                ('rich','同分较新篇','新篇摘要',2,'秘书处',0,'published','2026-08-28 10:00:00',100,0,0,0),
                ('rich','普通低热篇','低热摘要',1,'秘书处',0,'published','2026-08-15 10:00:00',5,0,0,0),
                ('rich','未上架置顶草稿','草稿摘要',1,'秘书处',1,'unpublished','2026-08-31 10:00:00',999,99,99,99)
                """);

        // 活动：1 场报名中且上轮播；1 场报名中不上轮播；1 场满额且上轮播；1 场手动截止且上轮播；1 场已结束且上轮播；1 场未上架且上轮播
        jdbc.update("""
                INSERT INTO event(title,category_id,cover_file_id,summary,location,start_time,end_time,reg_deadline,capacity,registered_count,status,show_in_banner,banner_notice) VALUES
                ('秋季返校交流会',4,2,'秋季活动摘要','示例礼堂','2026-09-10 09:00:00','2026-09-10 17:00:00','2026-09-08 18:00:00',50,12,'published',1,'名额火热报名中'),
                ('行业沙龙夜话',4,NULL,'沙龙摘要','示例咖啡馆','2026-09-12 19:00:00','2026-09-12 21:00:00','2026-09-11 18:00:00',30,5,'published',0,NULL),
                ('已满额茶话会',4,NULL,'满额摘要','示例茶室','2026-09-15 14:00:00','2026-09-15 17:00:00','2026-09-14 18:00:00',10,10,'published',1,'已满额不应上轮播'),
                ('已截止见面会',4,NULL,'截止摘要','示例园区','2026-09-18 14:00:00','2026-09-18 17:00:00','2026-09-17 18:00:00',30,2,'closed',1,'已截止不应上轮播'),
                ('往期已结束活动',4,NULL,'往期摘要','示例操场','2026-08-01 09:00:00','2026-08-01 12:00:00','2026-07-30 18:00:00',30,10,'published',1,'往期不应上轮播'),
                ('未上架活动',4,NULL,'草稿摘要','示例教室','2026-09-20 09:00:00','2026-09-20 12:00:00','2026-09-19 18:00:00',30,0,'unpublished',1,'草稿不应上轮播')
                """);

        // 照片：5 张上架 + 1 张未上架
        jdbc.update("""
                INSERT INTO photo(title,category_id,file_id,status,sort) VALUES
                ('丹霞晨曦',3,3,'published',1),
                ('北江春色',3,3,'published',2),
                ('银杏大道',3,3,'published',3),
                ('礼堂合影',3,3,'published',4),
                ('第五张照片',3,3,'published',5),
                ('未上架照片',3,3,'unpublished',0)
                """);

        // 留言：1 条公开 + 1 条下架
        jdbc.update("""
                INSERT INTO guestbook_post(member_id,category_id,content,status,review_status,comment_count) VALUES
                (1,5,'祝母校越办越好','approved','reviewed',2),
                (1,5,'已下架留言不应返回','hidden','reviewed',0)
                """);
    }
}
