package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/** Real transactions on H2 or an opt-in isolated MySQL DB; never the running demo DB. */
class AutoPlacementConcurrencyTests {
    private TestDatabases database;
    private Db db;
    private MatchService service;
    private ExecutorService workers;
    private long club;
    private long event;
    private long sequence;

    @BeforeEach
    void setup() {
        database = TestDatabases.open(); db = database.db();
        Access access = new Access(db);
        ProxyFactory factory = new ProxyFactory(new MatchService(db, access, new Activity(db, Clock.systemUTC())));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(database.dataSource()), new AnnotationTransactionAttributeSource()));
        service = (MatchService) factory.getProxy();
        long owner = db.insert("insert into app_users(name,email,password_hash) values('운영자','operator@test.local','unused')");
        club = db.insert("insert into clubs(name,sport,region) values('자동 이동 동시성 연습','BADMINTON','서울')");
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'OWNER','ACTIVE')", club, owner);
        event = db.insert("insert into events(club_id,title,sport,starts_at,ends_at,capacity,courts,court_capacity,cancel_until,promotion_until,payment_due) values(?,'동시 이동','BADMINTON','2099-12-01 20:00:00','2099-12-01 22:00:00',20,1,4,'2099-12-01 18:00:00','2099-12-01 18:00:00','2099-12-01 20:00:00')", club);
        workers = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void cleanup() throws InterruptedException {
        SecurityContextHolder.clearContext();
        if (workers != null) { workers.shutdownNow(); workers.awaitTermination(5, TimeUnit.SECONDS); }
        if (database != null) database.close();
    }

    @RepeatedTest(3)
    void concurrentMovesForLastCourtSlotKeepOneRestingAndPreserveAllAssignments() throws Exception {
        person("GAME", "A"); person("GAME", "A"); person("GAME", "B");
        long first = person("REST", ""), second = person("REST", "");
        List<Object> results = race(first, second);
        assertEquals(1, results.stream().filter(Boolean.TRUE::equals).count());
        Object failure = results.stream().filter(r -> !Boolean.TRUE.equals(r)).findFirst().orElseThrow();
        assertInstanceOf(ResponseStatusException.class, failure);
        assertEquals(400, ((ResponseStatusException) failure).getStatusCode().value());
        assertEquals(4, count("select count(*) n from assignments where event_id=? and category='GAME'", event));
        assertEquals(1, count("select count(*) n from assignments where event_id=? and category='REST'", event));
        assertEquals(5, count("select count(*) n from assignments where event_id=?", event));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and user_id in (?,?)", event, first, second));
        assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action='MATCH_ADJUSTED'", club));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and side='A'", event));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and side='B'", event));
    }

    @RepeatedTest(3)
    void concurrentMovesChooseTeamsFromCommittedStateRatherThanBothChoosingTheSameSide() throws Exception {
        person("GAME", "A"); person("GAME", "B");
        long first = person("REST", ""), second = person("REST", "");
        assertTrue(race(first, second).stream().allMatch(Boolean.TRUE::equals));
        assertEquals(4, count("select count(*) n from assignments where event_id=? and category='GAME'", event));
        assertEquals(0, count("select count(*) n from assignments where event_id=? and category='REST'", event));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and side='A'", event));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and side='B'", event));
        assertEquals(2, count("select count(*) n from audit_logs where club_id=? and action='MATCH_ADJUSTED'", club));
    }

    private List<Object> race(long first, long second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (long user : new long[]{first, second}) futures.add(workers.submit(() -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("operator@test.local", "unused", List.of()));
            ready.countDown();
            try {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                service.adjust(event, Map.of("user_id", user, "round_no", 1, "resource_label", "1번 코트", "auto_place", true));
                return Boolean.TRUE;
            } catch (ResponseStatusException failure) { return failure; }
            finally { SecurityContextHolder.clearContext(); }
        }));
        assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown();
        return List.of(futures.get(0).get(15, TimeUnit.SECONDS), futures.get(1).get(15, TimeUnit.SECONDS));
    }

    private long person(String category, String side) {
        long index = ++sequence;
        long user = db.insert("insert into app_users(name,email,password_hash) values(?,?, 'unused')", "자동 이동 회원 " + index, "player" + index + "@test.local");
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'MEMBER','ACTIVE')", club, user);
        db.insert("insert into registrations(event_id,user_id,status) values(?,?,'CONFIRMED')", event, user);
        db.insert("insert into assignments(event_id,round_no,resource_label,group_label,category,side,user_id) values(?,1,?,?,?,?,?)", event,
                category.equals("REST") ? "휴식 구역" : "1번 코트", category.equals("REST") ? "휴식" : "경기", category, side, user);
        return user;
    }

    private long count(String sql, Object... values) { return Db.id(db.one(sql, values), "n"); }
}
