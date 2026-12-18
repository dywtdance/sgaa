package org.sgaa.event.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.ibatis.session.SqlSessionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.file.FileStorage;
import org.sgaa.config.AuditFieldHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.event.service.AdminEventService;
import org.sgaa.event.service.EventQueryService;
import org.sgaa.event.service.RegistrationService;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.service.AdminCategoryService;
import org.sgaa.support.TestAuth;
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

/** 两条 JWT 链及方法授权、真实事务和 V1 表。每个并发请求使用独立数据库连接。 */
@SpringJUnitWebConfig(EventApiTest.Config.class)
class EventApiTest {
    @Configuration
    @EnableWebMvc
    @EnableTransactionManagement
    @MapperScan({"org.sgaa.event.mapper", "org.sgaa.site.mapper", "org.sgaa.system.mapper", "org.sgaa.notify.mapper",
            "org.sgaa.article.mapper", "org.sgaa.photo.mapper"})
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class,
            EventController.class, AdminEventController.class, EventQueryService.class, AdminEventService.class,
            RegistrationService.class, NotificationService.class, OperationLogService.class, AdminCategoryService.class})
    static class Config {
        @Bean Clock clock() { return TestAuth.fixedClock(); }
        @Bean JsonMapper jsonMapper() { return JsonMapper.builder().build(); }
        @Bean AuthProperties authProperties() { return TestAuth.properties(); }
        @Bean JwtTokenService tokens() { return TestAuth.jwtTokenService(); }
        @Bean AdminPrincipalService admins() { return mock(AdminPrincipalService.class); }
        @Bean MemberPrincipalService members() { return mock(MemberPrincipalService.class); }
        @Bean FileStorage storage() { return mock(FileStorage.class); }

        @Bean
        JdbcDataSource db() {
            var db = new JdbcDataSource();
            db.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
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

    private static final String EVENTS = "/api/events";
    private static final String JOIN = EVENTS + "/1/registration";
    private static final String ADMIN = "/api/admin/events";
    private static final String LIST = ADMIN + "/1/registrations";
    private static final String CHECK = LIST + "/1/check-in";
    private static final String EXPORT = ADMIN + "/1/export";
    private static final String FORM = """
            {"name":"虚构校友","phone":"13000000000","attendees":2,"remark":"=1,\\"双引号\\"\\r\\n次行"}
            """;
    private static final String EDIT = """
            {"title":"云杉 100%_读书会","categoryId":1,"location":"虚构书屋","capacity":5,"showInBanner":false,
             "startTime":"2026-09-03T10:00:00","endTime":"2026-09-03T12:00:00",
             "regDeadline":"2026-09-02T10:00:00","content":"读书会","photoIds":[],"articleIds":[1]}
            """;

    @Autowired WebApplicationContext context;
    @Autowired JdbcDataSource db;
    @Autowired JwtTokenService tokens;
    @Autowired AdminPrincipalService admins;
    @Autowired MemberPrincipalService members;
    private JdbcTemplate jdbc;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        jdbc = new JdbcTemplate(db);
        String sql = new ClassPathResource("db/migration/V1__init_schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String table : List.of("event", "event_registration", "event_article", "event_photo", "photo", "article",
                "category", "upload_file", "notification", "sys_operation_log")) {
            jdbc.execute("DROP TABLE IF EXISTS " + table);
            int start = sql.indexOf("CREATE TABLE " + table + " (");
            jdbc.execute(sql.substring(start, sql.indexOf(" ENGINE", start))
                    .replace(" COLLATE utf8mb4_bin", "").replace(" JSON ", " CLOB "));
        }
        jdbc.update("INSERT INTO category(scope,name) VALUES ('event','返校聚会')");
        jdbc.update("INSERT INTO article(title,status) VALUES ('读书会回顾','published')");
        jdbc.update("""
                INSERT INTO event(title,status,capacity,start_time,end_time,reg_deadline)
                VALUES ('云杉漫步','published',3,'2026-09-03 09:00:00','2026-09-03 12:00:00','2026-09-02 10:00:00')
                """);
        when(members.load(anyLong())).thenAnswer(invocation -> {
            long id = invocation.getArgument(0);
            String status = switch ((int) id) {
                case 2 -> "pending";
                case 3 -> "rejected";
                case 4 -> "disabled";
                default -> "approved";
            };
            return Optional.of(new MemberPrincipal(id, status, false));
        });
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    private ResultActions member(long id, MockHttpServletRequestBuilder request) throws Exception {
        if (id != 0) request.header("Authorization", "Bearer " + tokens.issue(TokenRealm.MEMBER, id).value());
        return mvc.perform(request.contextPath("/api").contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions admin(String permission, MockHttpServletRequestBuilder request) throws Exception {
        when(admins.load(90L)).thenReturn(Optional.of(new AdminPrincipal(90, "test", "测试", false, Set.of(permission))));
        return mvc.perform(request.contextPath("/api").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + tokens.issue(TokenRealm.ADMIN, 90).value()));
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private void seats(int expected) {
        assertEquals(expected, count("SELECT registered_count FROM event WHERE id=1"));
        assertEquals(expected, count("SELECT COALESCE(SUM(attendees),0) FROM event_registration WHERE status='confirmed'"));
    }

    @Test
    void lastSeatGoesToOneMemberAndCancellationReleasesTheWholeParty() throws Exception {
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        var barrier = new CyclicBarrier(12);
        var results = new ArrayList<Future<Integer>>();
        try (var pool = Executors.newFixedThreadPool(12)) {
            for (long id = 10; id < 22; id++) {
                long participant = id;
                results.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return member(participant, post(JOIN).content(FORM.replace(":2", ":1")))
                            .andReturn().getResponse().getStatus();
                }));
            }
            int winners = 0;
            for (var result : results) {
                int code = result.get(20, TimeUnit.SECONDS);
                if (code == 200) winners++;
                else assertEquals(409, code);
            }
            assertEquals(1, winners);
        }
        seats(3);
        member(0, get(EVENTS + "/1")).andExpect(jsonPath("$.data.event.phase").value("full"));
        member(8, post(JOIN).content(FORM)).andExpect(jsonPath("$.code").value(40901));
        member(1, delete(JOIN)).andExpect(status().isOk());
        member(1, delete(JOIN)).andExpect(status().isConflict());
        seats(1);
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        seats(3);
        assertEquals(2, count("SELECT COUNT(*) FROM event_registration"));
        assertEquals(4, count("SELECT COUNT(*) FROM notification WHERE audience='member'"));
    }

    @Test
    void roleMatrixAndPrivateReceipt() throws Exception {
        for (int id : List.of(0, 2, 3, 4)) {
            int code = id == 0 ? 40100 : id == 4 ? 40302 : 40301;
            member(id, get(EVENTS + "/1")).andExpect(status().isOk());
            for (var request : List.of(post(JOIN).content(FORM), delete(JOIN))) {
                member(id, request).andExpect(status().is(code / 100)).andExpect(jsonPath("$.code").value(code));
            }
        }
        seats(0);
        assertEquals(0, count("SELECT COUNT(*) FROM notification"));
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        member(5, delete(JOIN)).andExpect(status().isConflict());
        member(5, get(EVENTS + "/1")).andExpect(jsonPath("$.data.registration").doesNotExist());
        member(1, get(EVENTS + "/1")).andExpect(jsonPath("$.data.registration.attendees").value(2));
        member(1, get(EVENTS + "?filter=mine")).andExpect(jsonPath("$.data.total").value(1));
        member(5, get(EVENTS + "?filter=mine")).andExpect(jsonPath("$.data.total").value(0));
        seats(2);
    }

    @Test
    void invalidInputClosedEndedAndUnpublished() throws Exception {
        for (String bad : List.of(FORM.replace("13000000000", "12345"), FORM.replace(":2", ":8"),
                FORM.replace(":2", ":0"), FORM.replace(":2", ":1.5"))) {
            member(1, post(JOIN).content(bad)).andExpect(status().isBadRequest());
        }
        member(1, post(JOIN).content(FORM.replace(":2", ":4"))).andExpect(jsonPath("$.code").value(40901));
        jdbc.update("UPDATE event SET status='closed'");
        member(1, post(JOIN).content(FORM)).andExpect(status().isConflict());
        jdbc.update("UPDATE event SET status='published',reg_deadline='2026-09-01 09:59:59'");
        member(0, get(EVENTS + "?filter=closed")).andExpect(jsonPath("$.data.records[0].phase").value("deadline"));
        member(1, post(JOIN).content(FORM)).andExpect(status().isConflict());
        jdbc.update("UPDATE event SET end_time='2026-09-01 09:59:59'");
        member(0, get(EVENTS + "?filter=past")).andExpect(jsonPath("$.data.records[0].phase").value("ended"));
        member(1, post(JOIN).content(FORM)).andExpect(status().isConflict());
        jdbc.update("UPDATE event SET status='unpublished'");
        member(0, get(EVENTS)).andExpect(jsonPath("$.data.total").value(0));
        for (var request : List.of(get(EVENTS + "/1"), post(JOIN).content(FORM), delete(JOIN))) {
            member(1, request).andExpect(status().isNotFound());
        }
        seats(0);
    }

    @Test
    void unlimitedDuplicateRollsBackAndZeroCounterCannotUnderflow() throws Exception {
        jdbc.update("UPDATE event SET capacity=0");
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        member(1, post(JOIN).content(FORM)).andExpect(status().isConflict());
        member(5, post(JOIN).content(FORM)).andExpect(status().isOk());
        seats(4);
        jdbc.update("UPDATE event SET registered_count=0");
        member(1, delete(JOIN)).andExpect(status().isConflict());
        assertEquals(0, count("SELECT registered_count FROM event"));
        assertEquals(2, count("SELECT COUNT(*) FROM event_registration WHERE status='confirmed'"));
    }

    @Test
    void adminWorkflowFiltersReviewsAndAuditsChanges() throws Exception {
        admin("event:edit", post(ADMIN).content(EDIT)).andExpect(status().isOk());
        member(0, get(EVENTS + "/2")).andExpect(status().isNotFound());
        admin("event:edit", put(ADMIN + "/2").content(EDIT)).andExpect(status().isOk());
        admin("event:publish", put(ADMIN + "/2/status").content("{\"status\":\"published\"}")).andExpect(status().isOk());
        admin("event:view", get(ADMIN).param("keyword", "%_")).andExpect(jsonPath("$.data.total").value(1));
        member(0, get(EVENTS + "/2")).andExpect(jsonPath("$.data.articles[0].title").value("读书会回顾"))
                .andExpect(jsonPath("$.data.event.started").value(false));
        jdbc.update("UPDATE article SET status='unpublished'");
        member(0, get(EVENTS + "/2")).andExpect(jsonPath("$.data.articles").isEmpty());
        admin("event:publish", put(ADMIN + "/2/status").content("{\"status\":\"unpublished\"}")).andExpect(status().isOk());
        member(1, get(EVENTS + "/2")).andExpect(status().isNotFound());
        assertEquals(List.of("create", "update", "publish", "unpublish"), actions());
    }

    @Test
    void checkInIsConditionalAndExportUsesTheSameRoster() throws Exception {
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        admin("event:edit", put(ADMIN + "/1").content(EDIT.replace(":5", ":1"))).andExpect(status().isConflict());
        String check = "{\"checkedIn\":true}";
        admin("event:registration", put(CHECK).content(check)).andExpect(status().isOk());
        admin("event:registration", put(CHECK).content(check)).andExpect(status().isConflict());
        admin("event:registration", get(LIST)).andExpect(jsonPath("$.data[0].checkedIn").value(true));
        member(1, delete(JOIN)).andExpect(status().isConflict());
        seats(2);
        var response = admin("event:export", get(EXPORT)).andExpect(status().isOk()).andReturn().getResponse();
        String csv = response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF姓名,电话,人数,备注,报名时间,状态,签到状态\r\n"));
        assertTrue(csv.contains(",2,\"'=1,\"\"双引号\"\"\r\n次行\","));
        assertTrue(csv.endsWith(",已确认,已签到"));
        admin("event:registration", put(CHECK).content("{\"checkedIn\":false}")).andExpect(status().isOk());
        assertEquals(0, count("SELECT COUNT(*) FROM event_registration WHERE checked_in_at IS NOT NULL OR checked_in=1"));
        member(1, delete(JOIN)).andExpect(status().isOk());
        admin("event:registration", put(CHECK).content(check)).andExpect(status().isConflict());
        admin("event:registration", get(LIST)).andExpect(jsonPath("$.data").isEmpty());
        assertEquals(List.of("check_in", "export", "undo_check_in"), actions());
        assertEquals(0, count("SELECT COUNT(*) FROM sys_operation_log WHERE detail LIKE '%13000000000%'"));
    }

    @Test
    void cancellationAndCheckInCannotBothSucceed() throws Exception {
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var cancel = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return member(1, delete(JOIN)).andReturn().getResponse().getStatus();
            });
            var check = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return admin("event:registration", put(CHECK).content("{\"checkedIn\":true}"))
                        .andReturn().getResponse().getStatus();
            });
            int cancelled = cancel.get(10, TimeUnit.SECONDS);
            int checked = check.get(10, TimeUnit.SECONDS);
            assertTrue((cancelled == 200 && checked == 409) || (cancelled == 409 && checked == 200));
            seats(checked == 200 ? 2 : 0);
            assertEquals(checked == 200 ? 1 : 0, count("SELECT COUNT(*) FROM event_registration WHERE checked_in=1"));
            assertEquals(checked == 200 ? List.of("check_in") : List.of(), actions());
        }
    }

    @Test
    void reviewsAndCoverOnlyUseEligibleFilesAndPublishedContent() throws Exception {
        jdbc.update("""
                INSERT INTO upload_file(storage_type,path,mime_type,size_bytes,biz_type)
                VALUES ('local','photo/demo.jpg','image/jpeg',100,'photo'),
                       ('local','event_cover/demo.jpg','image/jpeg',200,'event_cover')
                """);
        jdbc.update("INSERT INTO photo(title,file_id,status) VALUES ('照片 100%_',1,'published')");
        String body = EDIT.replace("\"photoIds\":[]", "\"photoIds\":[1],\"coverFileId\":2")
                .replace("\"content\":\"读书会\"", "\"content\":\"<b>读书会</b>\\n第二行\"");
        admin("event:edit", get(ADMIN + "/options").param("keyword", "%_"))
                .andExpect(jsonPath("$.data.photos[0].id").value(1)).andExpect(jsonPath("$.data.articles").isEmpty());
        admin("event:edit", put(ADMIN + "/1").content(body.replace("\"coverFileId\":2", "\"coverFileId\":1")))
                .andExpect(status().isBadRequest());
        admin("event:edit", put(ADMIN + "/1").content(body)).andExpect(status().isOk());
        member(0, get(EVENTS + "/1")).andExpect(jsonPath("$.data.photos[0].title").value("照片 100%_"))
                .andExpect(jsonPath("$.data.cover.id").value(2))
                .andExpect(jsonPath("$.data.content").value("<b>读书会</b>\n第二行"));
        jdbc.update("UPDATE photo SET status='unpublished'");
        member(0, get(EVENTS + "/1")).andExpect(jsonPath("$.data.photos").isEmpty());
        admin("event:edit", put(ADMIN + "/1").content(body.replace("100%_", "应回滚")))
                .andExpect(status().isBadRequest());
        assertEquals(0, count("SELECT COUNT(*) FROM event WHERE title LIKE '%应回滚%'"));
        assertEquals(List.of("update"), actions());
    }

    @Test
    void forbiddenAdminRequestsHaveNoSideEffects() throws Exception {
        member(1, post(JOIN).content(FORM)).andExpect(status().isOk());
        for (var request : List.of(post(ADMIN).content(EDIT), put(ADMIN + "/1").content(EDIT), get(LIST),
                put(CHECK).content("{\"checkedIn\":true}"), get(EXPORT),
                put(ADMIN + "/1/status").content("{\"status\":\"unpublished\"}"))) {
            admin("event:view", request).andExpect(status().isForbidden());
        }
        admin("event:registration", get(EXPORT)).andExpect(status().isForbidden());
        admin("event:export", get(LIST)).andExpect(status().isForbidden());
        admin("event:edit", get(ADMIN)).andExpect(status().isForbidden());
        assertTrue(actions().isEmpty());
        assertEquals(1, count("SELECT COUNT(*) FROM event WHERE status='published' AND title='云杉漫步'"));
        assertEquals(1, count("SELECT COUNT(*) FROM event"));
        assertEquals(0, count("SELECT COUNT(*) FROM event_registration WHERE checked_in=1"));
        seats(2);
    }

    private List<String> actions() {
        return jdbc.queryForList("SELECT action FROM sys_operation_log WHERE module='event' ORDER BY id", String.class);
    }
}
