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

/** Runs against an isolated H2 DB, or the same opt-in real MySQL fixture as other race tests. */
class EventSpacesTests {
    private TestDatabases database; private Db db; private EventSpacesService service; private MatchService matches;
    private long owner, member, outsider, club, event; private int sequence;

    @BeforeEach void setup() {
        database = TestDatabases.open(); db = database.db();
        Access access = new Access(db); Activity activity = new Activity(db, Clock.systemUTC());
        DataSourceTransactionManager tx = new DataSourceTransactionManager(database.dataSource());
        service = proxy(new EventSpacesService(db, access, activity), tx, EventSpacesService.class);
        matches = proxy(new MatchService(db, access, activity), tx, MatchService.class);
        owner = user("운영자"); member = user("회원"); outsider = user("외부 회원");
        club = db.insert("insert into clubs(name,sport,region) values('공간 설정 테스트','BADMINTON','서울')");
        membership(owner, "OWNER"); membership(member, "MEMBER");
        event = db.insert("""
                insert into events(club_id,title,sport,starts_at,ends_at,capacity,courts,court_capacity,cancel_until,promotion_until,payment_due)
                values(?,'공간 테스트','BADMINTON','2099-12-01 20:00:00','2099-12-01 22:00:00',100,1,4,
                       '2099-12-01 18:00:00','2099-12-01 18:00:00','2099-12-01 20:00:00')
                """, club);
        login(owner);
    }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); if (database != null) database.close(); }

    @Test void savesZeroAndCustomCapacitiesAndValidatesDuplicateNumbersLabelsAndBounds() {
        service.update(event, Map.of("spaces", List.of(space(2, "보조 코트", 0), space(1, "중앙 코트", 17))));
        List<Map<String, Object>> rows = configured();
        assertEquals(2, rows.size()); assertEquals(1L, Db.id(rows.getFirst(), "space_no")); assertEquals(17L, Db.id(rows.getFirst(), "capacity"));
        assertEquals(0L, Db.id(rows.getLast(), "capacity"));
        for (List<Map<String, Object>> invalid : List.of(List.of(space(1, "코트", 4), space(1, "다른 코트", 5)),
                List.of(space(1, "Court", 4), space(2, "court", 5)), List.of(space(1, "휴식 구역", 4)),
                List.of(space(1, "코트", -1)), List.of(space(1, "코트", 1001)))) {
            assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", invalid)));
        }
        assertEquals("중앙 코트", configured().getFirst().get("label"));
    }

    @Test void shrinkingDeletingAndRenamingOccupiedSpacesRequireMovingPeopleToRestFirst() {
        participant("GAME", "A"); participant("GAME", "A");
        service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 3))));
        assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 2)))));
        assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 0)))));
        assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "이름 변경", 4)))));
        assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(2, "다른 코트", 4)))));
        assertEquals(3L, Db.id(configured().getFirst(), "capacity"));
        assertEquals(2, count("select count(*) n from assignments where event_id=? and category='GAME'", event));
    }

    @Test void membersMayReadButOnlyCurrentStaffCanEditOpenActiveClubs() {
        login(member); assertEquals(1, configured().size());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "코트", 4))))).getStatusCode().value());
        login(outsider); assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.get(event)).getStatusCode().value());
        login(owner);
        for (String status : List.of("COMPLETED", "CANCELLED")) {
            db.update("update events set status=? where id=?", status, event);
            assertEquals(400, assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "코트", 4))))).getStatusCode().value());
        }
        db.update("update events set status='OPEN' where id=?", event); db.update("update clubs set status='SUSPENDED' where id=?", club);
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "코트", 4))))).getStatusCode().value());
    }

    @Test void hiddenLegacyRoundsArePreservedAndDoNotBlockSingleAssignmentSpaceSettings() {
        long record = db.insert("insert into assignments(event_id,round_no,user_id,resource_label,category,side) values(?,2,?,'1번 코트','GAME','A')", event, member);
        service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 0))));
        assertEquals(record, Db.id(db.one("select id from assignments where event_id=? and round_no=2", event), "id"));
        db.update("update events set sport='BASKETBALL' where id=?", event);
        assertThrows(ResponseStatusException.class, () -> service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 0)))));
    }

    @RepeatedTest(3) void concurrentCapacityShrinkAndMoveUseOneLockedStateWithoutOverbooking() throws Exception {
        participant("GAME", "A"); participant("GAME", "B"); long moving = participant("REST", "");
        ExecutorService workers = Executors.newFixedThreadPool(2); CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try {
            Callable<Object> shrink = () -> service.update(event, Map.of("spaces", List.of(space(1, "1번 코트", 2))));
            Callable<Object> move = () -> { matches.adjust(event, Map.of("user_id", moving, "resource_label", "1번 코트", "auto_place", true)); return Map.of(); };
            List<Future<Object>> results = new ArrayList<>();
            for (Callable<Object> action : List.of(shrink, move)) results.add(workers.submit(() -> {
                login(owner); ready.countDown();
                try { assertTrue(start.await(5, TimeUnit.SECONDS)); return action.call(); }
                catch (ResponseStatusException rejected) { return rejected; }
                finally { SecurityContextHolder.clearContext(); }
            }));
            assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown();
            List<Object> outcomes = List.of(results.getFirst().get(15, TimeUnit.SECONDS), results.getLast().get(15, TimeUnit.SECONDS));
            assertEquals(1, outcomes.stream().filter(ResponseStatusException.class::isInstance).count());
            assertEquals(400, ((ResponseStatusException) outcomes.stream().filter(ResponseStatusException.class::isInstance).findFirst().orElseThrow()).getStatusCode().value());
            int capacity = (int) Db.id(configured().getFirst(), "capacity");
            assertTrue(count("select count(*) n from assignments where event_id=? and category='GAME'", event) <= capacity);
            assertEquals(3, count("select count(*) n from assignments where event_id=?", event));
            assertEquals(1, count("select count(*) n from audit_logs where club_id=? and action in ('EVENT_SPACES_UPDATED','MATCH_ADJUSTED')", club));
        } finally { start.countDown(); workers.shutdownNow(); workers.awaitTermination(5, TimeUnit.SECONDS); }
    }

    @SuppressWarnings("unchecked") private List<Map<String, Object>> configured() { return (List<Map<String, Object>>) service.get(event).get("spaces"); }
    private Map<String, Object> space(int number, String label, int capacity) { return Map.of("space_no", number, "label", label, "capacity", capacity); }
    private long user(String name) { int id = sequence++; return db.insert("insert into app_users(name,email,password_hash) values(?,?,'unused')", name + id, "spaces" + id + "@test.local"); }
    private void membership(long user, String role) { db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,?,'ACTIVE')", club, user, role); }
    private long participant(String category, String side) {
        long user = user("운동 회원"); membership(user, "MEMBER");
        db.insert("insert into registrations(event_id,user_id,status) values(?,?,'CONFIRMED')", event, user);
        db.insert("insert into assignments(event_id,round_no,user_id,resource_label,group_label,category,side) values(?,1,?,?,?,?,?)", event, user,
                category.equals("REST") ? "휴식 구역" : "1번 코트", category.equals("REST") ? "휴식" : "경기", category, side);
        return user;
    }
    private void login(long user) { SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(Db.str(db.one("select email from app_users where id=?", user), "email"), "", List.of())); }
    private int count(String sql, Object... args) { return ((Number) db.one(sql, args).get("n")).intValue(); }
    private <T> T proxy(T target, DataSourceTransactionManager tx, Class<T> type) { ProxyFactory factory = new ProxyFactory(target); factory.setProxyTargetClass(true); factory.addAdvice(new TransactionInterceptor(tx, new AnnotationTransactionAttributeSource())); return type.cast(factory.getProxy()); }
}
