package kr.clubmate;

import kr.clubmate.controller.*;
import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** Real concurrent transactions: queue after the actor read, then commit another club mutation. */
class CoreConcurrencyTests {
    private final Clock clock = Clock.fixed(LocalDateTime.of(2026, 11, 16, 11, 0)
            .atZone(ZoneId.of("Asia/Seoul")).toInstant(), ZoneId.of("Asia/Seoul"));
    private TestDatabases database;
    private GatedDb db;
    private ClubController clubs;
    private ExecutorService workers;
    private long owner;
    private long first;
    private long second;
    private long club;

    @BeforeEach
    void setup() {
        database = TestDatabases.open();
        db = new GatedDb(new JdbcTemplate(database.dataSource()));
        Access access = new Access(db);
        Activity activity = new Activity(db, clock);
        DataSourceTransactionManager transactions = new DataSourceTransactionManager(database.dataSource());
        EventService events = proxy(new EventService(db, access, activity, clock), transactions, EventService.class);
        clubs = proxy(new ClubController(db, access, activity, clock, new StandardEnvironment(), events), transactions, ClubController.class);
        owner = user("owner");
        first = user("first");
        second = user("second");
        club = db.insert("insert into clubs(name,sport,region,join_policy) values('동시성 테스트 클럽','BADMINTON','서울','OPEN')");
        membership(owner, "OWNER", "ACTIVE");
        workers = Executors.newFixedThreadPool(2);
        login(owner);
    }

    @AfterEach
    void cleanup() throws InterruptedException {
        if (db != null) db.release();
        if (workers != null) { workers.shutdownNow(); workers.awaitTermination(5, TimeUnit.SECONDS); }
        if (database != null) database.close();
        SecurityContextHolder.clearContext();
    }

    @RepeatedTest(5)
    void duplicateJoinRequestsShareOneMembershipAndOneActivePeriod() throws Exception {
        Future<Object> queued = paused(first, () -> clubs.join(club, Map.of("message", "가입 신청")));
        awaitQueued();
        login(first);
        assertEquals("ACTIVE", clubs.join(club, Map.of()).get("status"));
        db.release();
        Object result = queued.get(10, TimeUnit.SECONDS);
        assertInstanceOf(Map.class, result);
        assertEquals("ACTIVE", ((Map<?, ?>) result).get("status"));
        assertEquals(1, count("select count(*) n from memberships where club_id=? and user_id=? and status='ACTIVE'", club, first));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=? and user_id=? and left_at is null", club, first));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='MEMBERSHIP_JOIN'", club));
    }

    @RepeatedTest(5)
    void duplicateApprovalProducesOneApprovalAndOneMembershipPeriod() throws Exception {
        membership(first, "MEMBER", "PENDING");
        Future<Object> queued = paused(owner, () -> clubs.memberAction(club, first, Map.of("action", "APPROVE")));
        awaitQueued();
        login(owner);
        clubs.memberAction(club, first, Map.of("action", "APPROVE"));
        db.release();
        alreadyProcessed(queued.get(10, TimeUnit.SECONDS));
        assertEquals("ACTIVE", member(first).get("status"));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=? and user_id=?", club, first));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='MEMBER_APPROVE'", club));
        assertEquals(1, count("select count(*) n from notifications where user_id=? and type='MEMBERSHIP'", first));
    }

    @RepeatedTest(5)
    void duplicateExpulsionClosesOnePeriodAndNotifiesOnce() throws Exception {
        membership(first, "MEMBER", "ACTIVE");
        Map<String, Object> action = Map.of("action", "EXPEL", "reason", "운영 규칙 위반 확인");
        Future<Object> queued = paused(owner, () -> clubs.memberAction(club, first, action));
        awaitQueued();
        login(owner);
        clubs.memberAction(club, first, action);
        db.release();
        alreadyProcessed(queued.get(10, TimeUnit.SECONDS));
        assertEquals("EXPELLED", member(first).get("status"));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=? and user_id=? and end_reason='EXPELLED' and left_at is not null", club, first));
        assertEquals(0, count("select count(*) n from membership_periods where club_id=? and user_id=? and left_at is null", club, first));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='MEMBER_EXPEL'", club));
        assertEquals(1, count("select count(*) n from notifications where user_id=? and type='MEMBERSHIP'", first));
    }

    @RepeatedTest(5)
    void duplicateTransferAcceptanceCannotCreateTwoOwnersOrTwoAcceptanceNotices() throws Exception {
        membership(first, "MEMBER", "ACTIVE");
        long transfer = db.insert("insert into transfer_requests(club_id,from_user_id,to_user_id) values(?,?,?)", club, owner, first);
        Future<Object> queued = paused(first, () -> clubs.acceptTransfer(club, transfer, Map.of("accept", true)));
        awaitQueued();
        login(first);
        clubs.acceptTransfer(club, transfer, Map.of("accept", true));
        db.release();
        alreadyProcessed(queued.get(10, TimeUnit.SECONDS));
        assertEquals("ACCEPTED", db.one("select status from transfer_requests where id=?", transfer).get("status"));
        assertEquals("OWNER", member(first).get("role"));
        assertEquals("MEMBER", member(owner).get("role"));
        assertEquals(1, count("select count(*) n from memberships where club_id=? and status='ACTIVE' and role='OWNER'", club));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='TRANSFER_ACCEPTED'", club));
        assertEquals(1, count("select count(*) n from notifications where user_id=? and type='TRANSFER'", owner));
    }

    @RepeatedTest(5)
    void joinQueuedBeforeLeaveReopensMembershipAfterTheLeaveCommits() throws Exception {
        membership(first, "MEMBER", "ACTIVE");
        Future<Object> queued = paused(first, () -> clubs.join(club, Map.of("message", "다시 가입")));
        awaitQueued();
        login(first);
        clubs.leave(club);
        assertEquals("LEFT", member(first).get("status"));
        db.release();
        Object result = queued.get(10, TimeUnit.SECONDS);
        assertInstanceOf(Map.class, result);
        assertEquals("ACTIVE", ((Map<?, ?>) result).get("status"));
        assertEquals("ACTIVE", member(first).get("status"));
        assertNull(member(first).get("left_at"));
        assertEquals(2, count("select count(*) n from membership_periods where club_id=? and user_id=?", club, first));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=? and user_id=? and end_reason='LEFT'", club, first));
        assertEquals(1, count("select count(*) n from membership_periods where club_id=? and user_id=? and left_at is null", club, first));
    }

    @RepeatedTest(5)
    void staffDemotionBeforeQueuedApprovalRevokesItsAuthority() throws Exception {
        membership(first, "STAFF", "ACTIVE");
        membership(second, "MEMBER", "PENDING");
        Future<Object> queued = paused(first, () -> clubs.memberAction(club, second, Map.of("action", "APPROVE")));
        awaitQueued();
        login(owner);
        clubs.memberAction(club, first, Map.of("action", "DEMOTE"));
        db.release();
        ResponseStatusException rejected = assertInstanceOf(ResponseStatusException.class, queued.get(10, TimeUnit.SECONDS));
        assertEquals(403, rejected.getStatusCode().value());
        assertEquals("PENDING", member(second).get("status"));
        assertEquals(0, count("select count(*) n from audit_logs where club_id=? and action='MEMBER_APPROVE'", club));
        assertEquals(0, count("select count(*) n from membership_periods where club_id=? and user_id=?", club, second));
    }

    private <T> T proxy(T target, DataSourceTransactionManager transactions, Class<T> type) {
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        // ClubController mutation methods have package visibility, as supported by Spring's class proxies.
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource(false)));
        return type.cast(factory.getProxy());
    }
    private long user(String name) {
        return db.insert("insert into app_users(name,email,password_hash) values(?,?,'unused')", name, name + "@core-race.local");
    }
    private void membership(long user, String role, String status) {
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,?,?)", club, user, role, status);
        if ("ACTIVE".equals(status)) db.insert("insert into membership_periods(club_id,user_id,role,joined_at) values(?,?,?,?)", club, user, role, LocalDateTime.now(clock).minusDays(1));
    }
    private Map<String, Object> member(long user) {
        return db.one("select * from memberships where club_id=? and user_id=?", club, user);
    }
    private void login(long user) {
        String email = Db.str(db.one("select email from app_users where id=?", user), "email");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(email, "", List.of()));
    }
    private Future<Object> paused(long user, Callable<Object> action) {
        db.arm();
        return workers.submit(() -> {
            Thread.currentThread().setName("paused-core-request");
            login(user);
            try { return action.call(); }
            catch (ResponseStatusException rejected) { return rejected; }
            finally { SecurityContextHolder.clearContext(); }
        });
    }
    private void awaitQueued() throws InterruptedException {
        assertTrue(db.waiting.await(5, TimeUnit.SECONDS), "queued request did not finish its actor SELECT");
    }
    private int count(String sql, Object... args) { return ((Number) db.one(sql, args).get("n")).intValue(); }
    private void alreadyProcessed(Object result) {
        ResponseStatusException rejected = assertInstanceOf(ResponseStatusException.class, result);
        assertTrue(List.of(400, 404).contains(rejected.getStatusCode().value()), "a duplicate must be a business rejection");
    }

    private static class GatedDb extends Db {
        volatile CountDownLatch waiting = new CountDownLatch(1);
        volatile CountDownLatch proceed = new CountDownLatch(1);
        final AtomicBoolean used = new AtomicBoolean();
        GatedDb(JdbcTemplate jdbc) { super(jdbc); }
        void arm() { waiting = new CountDownLatch(1); proceed = new CountDownLatch(1); used.set(false); }
        void release() { proceed.countDown(); }
        @Override public List<Map<String, Object>> all(String sql, Object... args) {
            List<Map<String, Object>> result = super.all(sql, args);
            if (Thread.currentThread().getName().equals("paused-core-request")
                    && sql.toUpperCase(Locale.ROOT).contains("FROM APP_USERS WHERE EMAIL=?")
                    && used.compareAndSet(false, true)) {
                waiting.countDown();
                try {
                    if (!proceed.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("core concurrency gate timed out");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
            }
            return result;
        }
    }
}
