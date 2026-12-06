package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class EventServiceTests {
    Db db; EventService events; MutableClock clock; long club; List<Long> users; HikariDataSource dataSource;
    @BeforeEach void setup() {
        dataSource=new HikariDataSource();dataSource.setJdbcUrl("jdbc:h2:mem:event-"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");dataSource.setUsername("sa");dataSource.setPassword("");dataSource.setMaximumPoolSize(8);var ds=dataSource;
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        db=new Db(new JdbcTemplate(ds));clock=new MutableClock(LocalDateTime.of(2026,11,16,11,0));
        EventService target=new EventService(db,new Access(db),new Activity(db,clock),clock);
        ProxyFactory proxy=new ProxyFactory(target);proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds),new AnnotationTransactionAttributeSource()));
        events=(EventService)proxy.getProxy();users=new ArrayList<>();
        for(int i=0;i<8;i++)users.add(db.insert("INSERT INTO app_users(name,email,password_hash) VALUES(?,?,?)","회원"+i,"u"+i+"@test.local","unused"));
        club=db.insert("INSERT INTO clubs(name,sport,region,venue,bank_name,bank_account,bank_holder) VALUES(?,?,?,?,?,?,?)","테스트 클럽","BADMINTON","서울","체육관","테스트은행","1234-5678","클럽장");
        for(int i=0;i<7;i++)db.insert("INSERT INTO memberships(club_id,user_id,role,status) VALUES(?,?,?,?)",club,users.get(i),i==0?"OWNER":"MEMBER","ACTIVE");
        login(0);
    }
    @AfterEach void clear() {SecurityContextHolder.clearContext();if(dataSource!=null)dataSource.close();}
    void login(int i){SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated("u"+i+"@test.local","",List.of()));}
    long event(int capacity) {
        login(0);return ((Number)events.create(club,new HashMap<>(Map.of("title","화요일 운동","starts_at","2026-11-17T20:00","ends_at","2026-11-17T22:00","capacity",capacity,"fee",10000,"lesson_fee",5000,"payment_due","2026-11-17T18:00","cancel_until","2026-11-17T18:00","promotion_until","2026-11-17T19:00"))).get("id")).longValue();
    }
    Map<String,Object> reg(long event,int i) {return db.one("SELECT * FROM registrations WHERE event_id=? AND user_id=?",event,users.get(i));}
    @Test void capacityIsAtomicAndWaitersArePromotedInOrder() throws Exception {
        long event=event(2);ExecutorService pool=Executors.newFixedThreadPool(6);CountDownLatch go=new CountDownLatch(1);List<Future<?>> jobs=new ArrayList<>();
        try {
            for(int i=1;i<=6;i++){int member=i;jobs.add(pool.submit(()->{login(member);try{go.await();events.join(event,Map.of());}catch(InterruptedException e){Thread.currentThread().interrupt();throw new RuntimeException(e);}finally{SecurityContextHolder.clearContext();}}));}
            go.countDown();for(var job:jobs)job.get(20,TimeUnit.SECONDS);
        }finally{pool.shutdownNow();}
        assertEquals(2L,((Number)db.one("SELECT COUNT(*) n FROM registrations WHERE event_id=? AND status='CONFIRMED'",event).get("n")).longValue());
        assertEquals(4L,((Number)db.one("SELECT COUNT(*) n FROM registrations WHERE event_id=? AND status='WAITLIST'",event).get("n")).longValue());
        var first=db.one("SELECT * FROM registrations WHERE event_id=? AND status='WAITLIST' ORDER BY created_at,id LIMIT 1",event);
        var confirmed=db.one("SELECT user_id FROM registrations WHERE event_id=? AND status='CONFIRMED' ORDER BY id LIMIT 1",event);
        login(users.indexOf(((Number)confirmed.get("user_id")).longValue()));events.cancel(event);
        assertEquals("CONFIRMED",db.one("SELECT status FROM registrations WHERE id=?",first.get("id")).get("status"));
    }
    @Test void cancellationPreservesTransferClaimAndPaidCancellationRequiresRefund() {
        long event=event(1);login(1);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","회원1","amount",10000));login(2);events.join(event,Map.of());
        login(1);events.cancel(event);assertEquals("REQUESTED",reg(event,1).get("payment_status"));assertEquals("CONFIRMED",reg(event,2).get("status"));
        login(0);events.registrationAction(event,users.get(1),Map.of("action","CONFIRM_PAYMENT"));assertEquals("REFUND_DUE",reg(event,1).get("payment_status"));
        events.registrationAction(event,users.get(1),Map.of("action","REFUNDED","note","은행 이체로 10,000원 반환"));assertEquals("REFUNDED",reg(event,1).get("payment_status"));
        assertTrue(((Number)db.one("SELECT COUNT(*) n FROM audit_logs WHERE action IN ('CONFIRM_PAYMENT','REFUNDED')").get("n")).intValue()>=2);
    }
    @Test void promotionHasFreshPaymentDeadlineAndStopsAtCutoff() {
        long event=event(1);login(1);events.join(event,Map.of());login(2);events.join(event,Map.of());clock.set(LocalDateTime.of(2026,11,17,17,0));login(1);events.cancel(event);
        assertEquals(LocalDateTime.of(2026,11,17,20,0),Db.time(reg(event,2),"due_at"));
        login(3);events.join(event,Map.of());clock.set(LocalDateTime.of(2026,11,17,19,30));db.update("UPDATE registrations SET status='CANCELLED' WHERE event_id=? AND user_id=?",event,users.get(2));events.promote(event);
        assertEquals("WAITLIST",reg(event,3).get("status"));
    }
    @Test void reminderExcludesReportedTransfersAndIsIdempotentFor24Hours() {
        long event=event(4);login(1);events.join(event,Map.of());login(2);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","회원2","amount",10000));
        assertEquals(1,events.sendPaymentReminders());assertEquals(0,events.sendPaymentReminders());
        assertEquals(0L,((Number)db.one("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type='PAYMENT_REMINDER'",users.get(2)).get("n")).longValue());
    }
    @Test void recurringGenerationIsIdempotentAndSuspendedClubsStopGenerating() {
        login(0);var result=events.createRecurrence(club,Map.of("title","화요일 정기 운동","day_of_week",2,"start_time","20:00","weeks_ahead",4,"fee",10000));
        assertEquals(4,result.get("created"));assertEquals(0,events.generateRecurrences());
        clock.set(LocalDateTime.of(2026,11,24,11,0));assertEquals(1,events.generateRecurrences());
        db.update("UPDATE clubs SET status='SUSPENDED' WHERE id=?",club);clock.set(LocalDateTime.of(2026,12,1,11,0));assertEquals(0,events.generateRecurrences());
    }
    @SuppressWarnings("unchecked") @Test void memberCannotReadOthersFinanceOrOperateDeposits() {
        long event=event(3);login(1);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","비공개입금자명","amount",10000));
        login(2);events.join(event,Map.of());var detail=events.detail(event);var rows=(List<Map<String,Object>>)detail.get("registrations");
        assertTrue(rows.stream().noneMatch(row->row.containsKey("payer_name")||row.containsKey("payment_status")));
        assertThrows(ResponseStatusException.class,()->events.registrationAction(event,users.get(1),Map.of("action","CONFIRM_PAYMENT")));
        assertThrows(ResponseStatusException.class,()->events.finance(club,"2026-11","payment"));
        login(7);db.update("UPDATE app_users SET platform_admin=TRUE WHERE id=?",users.get(7));assertThrows(ResponseStatusException.class,()->events.finance(club,"2026-11","event"));
    }
    @Test void noShowRequiresFinishedEventAndReasonAndRemovesAllocation() {
        long event=event(3);login(1);events.join(event,Map.of());login(0);
        assertThrows(ResponseStatusException.class,()->events.registrationAction(event,users.get(1),Map.of("action","ATTENDANCE","attendance","NOSHOW","note","미참석")));
        clock.set(LocalDateTime.of(2026,11,18,0,0));
        assertThrows(ResponseStatusException.class,()->events.registrationAction(event,users.get(1),Map.of("action","ATTENDANCE","attendance","NOSHOW")));
        db.insert("INSERT INTO assignments(event_id,round_no,category,user_id) VALUES(?,?,?,?)",event,1,"GAME",users.get(1));
        events.registrationAction(event,users.get(1),Map.of("action","ATTENDANCE","attendance","NOSHOW","note","연락 없이 미참석"));
        assertEquals("NOSHOW",reg(event,1).get("attendance"));assertEquals(0L,((Number)db.one("SELECT COUNT(*) n FROM assignments WHERE event_id=?",event).get("n")).longValue());
        // 노쇼로 바뀌면 본인에게 알림이 가고, 같은 상태를 다시 저장해도 알림은 한 번뿐입니다.
        var notice=db.one("SELECT title,body FROM notifications WHERE user_id=? AND type='ATTENDANCE_NOSHOW'",users.get(1));
        assertEquals("노쇼로 기록되었습니다",notice.get("title"));assertTrue(Db.str(notice,"body").contains("연락 없이 미참석"));
        events.registrationAction(event,users.get(1),Map.of("action","ATTENDANCE","attendance","NOSHOW","note","연락 없이 미참석"));
        assertEquals(1L,((Number)db.one("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type='ATTENDANCE_NOSHOW'",users.get(1)).get("n")).longValue());
        events.registrationAction(event,users.get(1),Map.of("action","ATTENDANCE","attendance","ABSENT","note","사전 연락 확인"));
        assertEquals("불참으로 기록되었습니다",db.one("SELECT title FROM notifications WHERE user_id=? AND type='ATTENDANCE_ABSENT'",users.get(1)).get("title"));
    }
    @Test void amountMismatchCannotBeSilentlyConfirmedAndFreeEventsHaveNoReminder() {
        long event=event(3);login(1);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","회원1","amount",9000));login(0);
        assertThrows(ResponseStatusException.class,()->events.registrationAction(event,users.get(1),Map.of("action","CONFIRM_PAYMENT")));
        assertEquals("REQUESTED",reg(event,1).get("payment_status"));
        events.registrationAction(event,users.get(1),Map.of("action","RECHECK","note","1,000원 부족"));
        login(1);events.reportPayment(event,Map.of("payer_name","회원1","amount",10000));login(0);events.registrationAction(event,users.get(1),Map.of("action","CONFIRM_PAYMENT"));
        assertEquals("CONFIRMED",reg(event,1).get("payment_status"));
        long free=event(3);events.update(free,Map.of("fee",0,"lesson_fee",0));login(2);events.join(free,Map.of());assertThrows(ResponseStatusException.class,()->events.reportPayment(free,Map.of("payer_name","회원2","amount",100)));assertEquals(0,events.sendPaymentReminders());
    }
    @SuppressWarnings("unchecked") @Test void refundIsCountedInActualRefundMonthWithoutErasingOriginalIncome() {
        long event=event(3);login(1);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","회원1","amount",10000));login(0);events.registrationAction(event,users.get(1),Map.of("action","CONFIRM_PAYMENT"));
        login(1);events.cancel(event);clock.set(LocalDateTime.of(2026,12,1,10,0));login(0);events.registrationAction(event,users.get(1),Map.of("action","REFUNDED","note","12월 1일 계좌 반환"));
        Map<String,Object> november=(Map<String,Object>)events.finance(club,"2026-11","payment").get("summary"),december=(Map<String,Object>)events.finance(club,"2026-12","payment").get("summary");
        assertEquals(10000,((Number)november.get("confirmed")).intValue());assertEquals(0,((Number)november.get("refunded")).intValue());
        assertEquals(0,((Number)december.get("confirmed")).intValue());assertEquals(10000,((Number)december.get("refunded")).intValue());
        Map<String,Object> byEvent=(Map<String,Object>)events.finance(club,"2026-11","event").get("summary");assertEquals(10000,((Number)byEvent.get("confirmed")).intValue());assertEquals(10000,((Number)byEvent.get("refunded")).intValue());
    }
    @Test void paidEventsAndPaidRecurrencesRequireBankDetails() {
        db.update("UPDATE clubs SET bank_account='' WHERE id=?",club);
        assertThrows(ResponseStatusException.class,()->event(3));
        assertThrows(ResponseStatusException.class,()->events.createRecurrence(club,Map.of("title","정기 운동","day_of_week",2,"start_time","20:00","fee",10000)));
        assertNotNull(events.create(club,Map.of("title","무료 운동","starts_at","2026-11-17T20:00","ends_at","2026-11-17T22:00","fee",0)));
    }
    @Test void bulkAttendanceChangesOnlyPaidOrFreeUncheckedAndIsIdempotent() {
        long event=event(6);events.update(event,Map.of("fee",0,"lesson_fee",10000));
        for(int member=1;member<=6;member++){login(member);events.join(event,Map.of("lesson",member!=4));}
        login(3);events.reportPayment(event,Map.of("payer_name","회원3","amount",10000));login(0);
        for(int member:List.of(1,5,6))events.registrationAction(event,users.get(member),Map.of("action","CONFIRM_PAYMENT"));
        clock.set(LocalDateTime.of(2026,11,18,0,0));
        events.registrationAction(event,users.get(5),Map.of("action","ATTENDANCE","attendance","ABSENT","note","기존 불참"));
        events.registrationAction(event,users.get(6),Map.of("action","ATTENDANCE","attendance","NOSHOW","note","기존 노쇼"));
        var result=events.bulkAttendance(event,Map.of("attendance","PRESENT","note","일괄 출석 확인"));
        assertEquals(2,result.get("updated"));assertEquals(4,result.get("skipped"));
        assertEquals("PRESENT",reg(event,1).get("attendance"));assertEquals("PRESENT",reg(event,4).get("attendance"));
        assertEquals("UNCHECKED",reg(event,2).get("attendance"));assertEquals("UNCHECKED",reg(event,3).get("attendance"));
        assertEquals("ABSENT",reg(event,5).get("attendance"));assertEquals("NOSHOW",reg(event,6).get("attendance"));
        assertEquals(0,events.bulkAttendance(event,Map.of()).get("updated"));
        assertEquals(1L,Db.id(db.one("SELECT COUNT(*) n FROM audit_logs WHERE action='ATTENDANCE_BULK'"),"n"));
    }
    @Test void selectedBulkAttendanceSkipsWaitersCancelledUnknownIdsAndKeepsExistingNotes() {
        long event=event(1);events.update(event,Map.of("fee",0,"lesson_fee",0));
        login(1);events.join(event,Map.of());login(2);events.join(event,Map.of());login(3);events.join(event,Map.of());events.cancel(event);login(0);
        db.update("UPDATE registrations SET attendance_note='기존 메모' WHERE event_id=? AND user_id=?",event,users.get(1));
        var result=events.bulkAttendance(event,Map.of("user_ids",List.of(users.get(1),users.get(2),users.get(3),999999L)));
        assertEquals(1,result.get("updated"));assertEquals(3,result.get("skipped"));assertEquals("기존 메모",reg(event,1).get("attendance_note"));
        assertEquals("WAITLIST",reg(event,2).get("status"));assertEquals("UNCHECKED",reg(event,2).get("attendance"));assertEquals("CANCELLED",reg(event,3).get("status"));
        assertEquals(0,events.bulkAttendance(event,Map.of("user_ids",List.of())).get("updated"));
    }
    @Test void bulkAttendanceRejectsNonStaffCancelledEventsAndAnyNonPresentOperation() {
        long event=event(1);login(1);events.join(event,Map.of());
        assertEquals(403,assertThrows(ResponseStatusException.class,()->events.bulkAttendance(event,Map.of())).getStatusCode().value());login(0);
        assertThrows(ResponseStatusException.class,()->events.bulkAttendance(event,Map.of("attendance","NOSHOW")));
        assertThrows(ResponseStatusException.class,()->events.bulkAttendance(event,Map.of("user_ids",List.of(-1))));
        db.update("UPDATE events SET status='CANCELLED' WHERE id=?",event);
        assertThrows(ResponseStatusException.class,()->events.bulkAttendance(event,Map.of()));assertEquals("UNCHECKED",reg(event,1).get("attendance"));
    }
    @SuppressWarnings("unchecked") @Test void detailExposesSpacesAndHidesLegacyLaterRoundsForNonBasketballWithoutDeletingThem() {
        long event=event(2);login(1);events.join(event,Map.of());login(0);
        db.insert("INSERT INTO assignments(event_id,round_no,user_id,resource_label,group_label,category,side) VALUES(?,1,?,'1번 코트','경기','GAME','A')",event,users.get(1));
        db.insert("INSERT INTO assignments(event_id,round_no,user_id,resource_label,group_label,category,side) VALUES(?,2,?,'1번 코트','경기','GAME','B')",event,users.get(1));
        Map<String,Object> detail=events.detail(event);assertEquals(1,((List<Map<String,Object>>)detail.get("spaces")).size());assertEquals(1,((List<?>)detail.get("assignments")).size());
        assertEquals(2,Db.id(db.one("SELECT COUNT(*) n FROM assignments WHERE event_id=?",event),"n"));
        events.update(event,Map.of("sport","BASKETBALL","court_capacity",10));
        assertEquals(2,((List<?>)events.detail(event).get("assignments")).size());
    }
    @Test void eventSpaceShrinkRejectsOccupiedCourtsAndRollsBackConfigurationWithoutDeletingPlayers() {
        long event=event(4);for(int member=1;member<=4;member++){login(member);events.join(event,Map.of());
            db.insert("INSERT INTO assignments(event_id,round_no,user_id,resource_label,group_label,category,side) VALUES(?,1,?,'1번 코트','경기','GAME',?)",event,users.get(member),member<=2?"A":"B");}
        login(0);var before=db.all("SELECT * FROM assignments WHERE event_id=? ORDER BY id",event);
        assertThrows(ResponseStatusException.class,()->events.update(event,Map.of("court_capacity",2)));
        assertEquals(before,db.all("SELECT * FROM assignments WHERE event_id=? ORDER BY id",event));assertEquals(4,Db.id(db.one("SELECT court_capacity FROM events WHERE id=?",event),"court_capacity"));
        assertEquals(4,Db.id(db.one("SELECT capacity FROM event_spaces WHERE event_id=? AND space_no=1",event),"capacity"));
    }
    static class MutableClock extends Clock {
        private volatile Instant instant;private final ZoneId zone=ZoneId.of("Asia/Seoul");MutableClock(LocalDateTime time){set(time);}void set(LocalDateTime time){instant=time.atZone(zone).toInstant();}
        public ZoneId getZone(){return zone;}public Clock withZone(ZoneId zone){return Clock.fixed(instant,zone);}public Instant instant(){return instant;}
    }
}
