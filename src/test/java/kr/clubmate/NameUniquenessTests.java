package kr.clubmate;

import kr.clubmate.controller.*;
import kr.clubmate.service.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Clock;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Uses the production controllers, transaction advice, migrations and duplicate error mapping. */
class NameUniquenessTests {
    private TestDatabases database;
    private Db db;
    private MockMvc mvc;
    private long owner;
    private long other;
    private long club;

    @BeforeEach
    void setup() {
        database = TestDatabases.open();
        db = database.db();
        Clock clock = Clock.system(ZoneId.of("Asia/Seoul"));
        Access access = new Access(db);
        Activity activity = new Activity(db, clock);
        DataSourceTransactionManager tx = new DataSourceTransactionManager(database.dataSource());
        AuthController auth = new AuthController(proxy(new AccountService(db, new BCryptPasswordEncoder(4), clock, access), tx, AccountService.class), access, clock, registration -> null);
        EventService events = proxy(new EventService(db, access, activity, clock), tx, EventService.class);
        ClubController clubs = new ClubController(proxy(new ClubService(db, access, activity, clock, new StandardEnvironment(), events), tx, ClubService.class));
        MatchService profiles = proxy(new MatchService(db, access, activity), tx, MatchService.class);
        mvc = MockMvcBuilders.standaloneSetup(auth, clubs, new MatchController(profiles), new AvailabilityController(db, access))
                .setControllerAdvice(new ApiErrors()).build();
        owner = user("Member A", "member-a@test.local");
        other = user("Member B", "member-b@test.local");
        club = db.insert("insert into clubs(name,sport,region,join_policy) values('Racket Club','BADMINTON','서울','OPEN')");
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'OWNER','ACTIVE')", club, owner);
        login(owner);
    }

    @AfterEach
    void close() {
        SecurityContextHolder.clearContext();
        if (database != null) database.close();
    }

    @Test
    void emailAvailabilityAndRegistrationShareCaseAndOuterSpaceNormalization() throws Exception {
        SecurityContextHolder.clearContext();
        mvc.perform(get("/api/availability").param("type", "email").param("value", "  MEMBER-A@Test.Local  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.normalized").value("member-a@test.local"));
        mvc.perform(post("/api/auth/register").contentType("application/json")
                        .content(json(Map.of("name", "Unused Nickname", "email", "  MEMBER-A@Test.Local  ", "password", "UniquePass123!"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        assertEquals(2, count("select count(*) n from app_users"));
    }

    @Test
    void nicknameAndClubAvailabilityUseTheSameUnicodeAndCaseRulesAsWrites() throws Exception {
        SecurityContextHolder.clearContext();
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", "  Ｍｅｍｂｅｒ　　Ａ  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.normalized").value("Member A"));
        mvc.perform(post("/api/auth/register").contentType("application/json")
                        .content(json(Map.of("name", "  member a  ", "email", "fresh@test.local", "password", "UniquePass123!"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
        mvc.perform(get("/api/availability").param("type", "club").param("value", "  Ｒａｃｋｅｔ　　Ｃｌｕｂ  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.normalized").value("Racket Club"));
        login(other);
        mvc.perform(post("/api/clubs").contentType("application/json").content(json(clubBody("  racket club  "))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLUB_NAME_TAKEN"));
        assertEquals(1, count("select count(*) n from clubs"));
    }

    @Test
    void ownNicknameMayBeRetainedWhileAnotherUsersExclusionIsForbidden() throws Exception {
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", " member a ").param("excludeId", String.valueOf(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
        mvc.perform(put("/api/profile").contentType("application/json")
                        .content(json(Map.of("name", "Member A", "region", "서울", "bio", "소개 수정"))))
                .andExpect(status().isOk());
        assertEquals("소개 수정", db.one("select bio from app_users where id=?", owner).get("bio"));
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", "Member B").param("excludeId", String.valueOf(other)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/profile").contentType("application/json")
                        .content(json(Map.of("name", " member b ", "region", "서울", "bio", "변경 시도"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
        assertEquals("Member A", db.one("select name from app_users where id=?", owner).get("name"));
        SecurityContextHolder.clearContext();
        mvc.perform(get("/api/availability").param("type", "nickname").param("value", "Member A").param("excludeId", String.valueOf(owner)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyClubOwnerMayExcludeItsCurrentNameAndKeepItOnSettingsSave() throws Exception {
        mvc.perform(get("/api/availability").param("type", "club").param("value", "racket club").param("excludeId", String.valueOf(club)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
        mvc.perform(put("/api/clubs/" + club).contentType("application/json").content(json(clubBody("Racket Club"))))
                .andExpect(status().isOk());
        login(other);
        mvc.perform(get("/api/availability").param("type", "club").param("value", "Racket Club").param("excludeId", String.valueOf(club)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/clubs/" + club).contentType("application/json").content(json(clubBody("Renamed Club"))))
                .andExpect(status().isForbidden());
        assertEquals("Racket Club", db.one("select name from clubs where id=?", club).get("name"));
    }

    @Test
    void anotherExistingClubNameCannotBeUsedBySettingsAndEmailExclusionsAreRejected() throws Exception {
        db.insert("insert into clubs(name,sport,region) values('Another Club','TENNIS','서울')");
        mvc.perform(put("/api/clubs/" + club).contentType("application/json").content(json(clubBody("  ANOTHER CLUB  "))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLUB_NAME_TAKEN"));
        mvc.perform(get("/api/availability").param("type", "email").param("value", "member-a@test.local").param("excludeId", String.valueOf(owner)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/availability").param("type", "unknown").param("value", "value"))
                .andExpect(status().isBadRequest());
    }

    @RepeatedTest(3)
    void simultaneousSameEmailRegistrationsCommitOneAccountAndReturnEmailConflict() throws Exception {
        List<MvcResult> responses = race(
                () -> register("Email Racer One", "  RACE@Test.Local  "),
                () -> register("Email Racer Two", "race@test.local"));
        oneSuccessAndConflict(responses, "EMAIL_TAKEN");
        assertEquals(3, count("select count(*) n from app_users"));
        assertEquals(1, count("select count(*) n from app_users where email_key='race@test.local'"));
        assertEquals(0, count("select count(*) n from social_accounts"));
    }

    @RepeatedTest(3)
    void simultaneousSameNicknameRegistrationsCommitOneAccountAndReturnNicknameConflict() throws Exception {
        List<MvcResult> responses = race(
                () -> register("  Ｒａｃｅｒ　Ｎａｍｅ  ", "first-racer@test.local"),
                () -> register("racer name", "second-racer@test.local"));
        oneSuccessAndConflict(responses, "NICKNAME_TAKEN");
        assertEquals(3, count("select count(*) n from app_users"));
        assertEquals(1, count("select count(*) n from app_users where nickname_key='racer name'"));
        assertEquals(1, count("select count(*) n from app_users where email in ('first-racer@test.local','second-racer@test.local')"));
    }

    @RepeatedTest(3)
    void simultaneousSameClubNamesCreateOneClubWithoutOrphanMemberships() throws Exception {
        List<MvcResult> responses = race(
                () -> createClub(owner, "  Ｒａｃｅ　Ｃｌｕｂ  "),
                () -> createClub(other, "race club"));
        oneSuccessAndConflict(responses, "CLUB_NAME_TAKEN");
        assertEquals(2, count("select count(*) n from clubs"));
        long created = Db.id(db.one("select id from clubs where club_name_key='race club'"), "id");
        assertEquals(1, count("select count(*) n from memberships where club_id=?", created));
        assertEquals(1, count("select count(*) n from memberships where club_id=? and role='OWNER' and status='ACTIVE'", created));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=?", created));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='CLUB_CREATED'", created));
    }

    private MvcResult register(String nickname, String email) throws Exception {
        SecurityContextHolder.clearContext();
        return mvc.perform(post("/api/auth/register").contentType("application/json")
                .content(json(Map.of("name", nickname, "email", email, "password", "UniquePass123!")))).andReturn();
    }
    private MvcResult createClub(long actor, String name) throws Exception {
        login(actor);
        return mvc.perform(post("/api/clubs").contentType("application/json").content(json(clubBody(name)))).andReturn();
    }
    private List<MvcResult> race(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> results = new ArrayList<>();
            for (Callable<MvcResult> request : List.of(first, second)) results.add(workers.submit(() -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("concurrent registration start timed out");
                try { return request.call(); } finally { SecurityContextHolder.clearContext(); }
            }));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            return List.of(results.getFirst().get(15, TimeUnit.SECONDS), results.getLast().get(15, TimeUnit.SECONDS));
        } finally {
            start.countDown(); workers.shutdownNow(); workers.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
    private void oneSuccessAndConflict(List<MvcResult> responses, String code) throws Exception {
        assertEquals(List.of(200, 409), responses.stream().map(r -> r.getResponse().getStatus()).sorted().toList());
        String body = responses.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(body.contains("\"code\":\"" + code + "\""), body);
    }
    private long user(String name, String email) { return db.insert("insert into app_users(name,email,password_hash) values(?,?,'unused')", name, email); }
    private void login(long user) {
        String email = Db.str(db.one("select email from app_users where id=?", user), "email");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(email, "", List.of()));
    }
    private int count(String sql, Object... args) { return ((Number) db.one(sql, args).get("n")).intValue(); }
    private Map<String, Object> clubBody(String name) {
        return Map.of("name", name, "sport", "BADMINTON", "region", "서울", "description", "운동 클럽", "venue", "체육관", "address", "서울특별시 중구 세종대로 110", "visibility", "PUBLIC", "join_policy", "OPEN");
    }
    private <T> T proxy(T target, DataSourceTransactionManager tx, Class<T> type) {
        ProxyFactory factory = new ProxyFactory(target); factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(tx, new AnnotationTransactionAttributeSource(false)));
        return type.cast(factory.getProxy());
    }
    private String json(Map<String, Object> values) {
        StringJoiner result = new StringJoiner(",", "{", "}");
        values.forEach((key, value) -> result.add("\"" + escape(key) + "\":" + (value instanceof Number || value instanceof Boolean ? value : "\"" + escape(String.valueOf(value)) + "\"")));
        return result.toString();
    }
    private String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"); }
}
