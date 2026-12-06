package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** Deliberately stages the second transaction between authentication's snapshot and its lock. */
class EventConcurrencyTests {
    TestDatabases testDatabase;HikariDataSource dataSource;GatedDb db;EventService events;ExecutorService workers;long club;long owner;long first;long second;
    Clock clock=Clock.fixed(LocalDateTime.of(2026,11,16,11,0).atZone(ZoneId.of("Asia/Seoul")).toInstant(),ZoneId.of("Asia/Seoul"));
    @BeforeEach void setup(){
        testDatabase=TestDatabases.open();dataSource=testDatabase.dataSource();
        db=new GatedDb(new JdbcTemplate(dataSource));EventService target=new EventService(db,new Access(db),new Activity(db,clock),clock);ProxyFactory proxy=new ProxyFactory(target);proxy.setProxyTargetClass(true);proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource),new AnnotationTransactionAttributeSource()));events=(EventService)proxy.getProxy();
        owner=user("owner");first=user("first");second=user("second");club=db.insert("INSERT INTO clubs(name,sport,region,venue,bank_name,bank_account,bank_holder) VALUES('동시성 클럽','BADMINTON','서울','체육관','은행','1234','관리자')");
        for(long user:List.of(owner,first,second))db.insert("INSERT INTO memberships(club_id,user_id,role,status) VALUES(?,?,?,'ACTIVE')",club,user,user==owner?"OWNER":"MEMBER");
        workers=Executors.newFixedThreadPool(4);login(owner);
    }
    @AfterEach void teardown(){db.release();workers.shutdownNow();testDatabase.close();SecurityContextHolder.clearContext();}
    long user(String name){return db.insert("INSERT INTO app_users(name,email,password_hash) VALUES(?,?,?)",name,name+"@race.local","unused");}
    void login(long user){String name=Db.str(db.one("SELECT email FROM app_users WHERE id=?",user),"email");SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(name,"",List.of()));}
    long event(int capacity){login(owner);return ((Number)events.create(club,Map.of("title","동시성 운동","starts_at","2026-11-17T20:00","ends_at","2026-11-17T22:00","capacity",capacity,"fee",10000)).get("id")).longValue();}
    Future<Object> paused(long user,Callable<Object> action,Predicate<String> match){db.arm(match);return workers.submit(()->{Thread.currentThread().setName("paused-event-request");login(user);try{return action.call();}catch(ResponseStatusException rejected){return rejected;}finally{SecurityContextHolder.clearContext();}});}
    Predicate<String> eventLock(){return sql->sql.toUpperCase(Locale.ROOT).contains("FOR UPDATE");}
    void awaitPaused()throws InterruptedException{assertTrue(db.waiting.await(5,TimeUnit.SECONDS),"staged request did not reach its mutation lock");}
    int number(String sql,Object...args){return ((Number)db.one(sql,args).get("n")).intValue();}

    @RepeatedTest(5) void queuedLastSeatApplicantCannotUseAnEarlierSnapshot()throws Exception{
        long event=event(1);Future<Object> request=paused(first,()->events.join(event,Map.of()),eventLock());awaitPaused();login(second);events.join(event,Map.of());db.release();Object result=request.get(10,TimeUnit.SECONDS);
        assertFalse(result instanceof Throwable,"second application should become a waiter");assertEquals(1,number("SELECT COUNT(*) n FROM registrations WHERE event_id=? AND status='CONFIRMED'",event));assertEquals(1,number("SELECT COUNT(*) n FROM registrations WHERE event_id=? AND status='WAITLIST'",event));
    }
    @RepeatedTest(5) void expulsionBeforeQueuedJoinMustRevokeMembership()throws Exception{
        long event=event(2);Future<Object> request=paused(first,()->events.join(event,Map.of()),eventLock());awaitPaused();db.update("UPDATE memberships SET status='EXPELLED' WHERE club_id=? AND user_id=?",club,first);db.release();Object result=request.get(10,TimeUnit.SECONDS);
        assertInstanceOf(ResponseStatusException.class,result);assertEquals(0,number("SELECT COUNT(*) n FROM registrations WHERE event_id=? AND user_id=?",event,first));
    }
    @RepeatedTest(5) void concurrentConfirmationGeneratesOneConfirmationOnly()throws Exception{
        long event=event(2);login(first);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","first","amount",10000));
        Future<Object> request=paused(owner,()->{events.registrationAction(event,first,Map.of("action","CONFIRM_PAYMENT"));return "ok";},eventLock());awaitPaused();login(owner);events.registrationAction(event,first,Map.of("action","CONFIRM_PAYMENT"));db.release();Object result=request.get(10,TimeUnit.SECONDS);
        assertInstanceOf(ResponseStatusException.class,result);assertEquals(1,number("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type='PAYMENT_CONFIRMED'",first));assertEquals(1,number("SELECT COUNT(*) n FROM audit_logs WHERE action='CONFIRM_PAYMENT'"));
    }
    @RepeatedTest(5) void confirmationBeforeQueuedCancellationBecomesRefundDue()throws Exception{
        long event=event(2);login(first);events.join(event,Map.of());events.reportPayment(event,Map.of("payer_name","first","amount",10000));
        Future<Object> request=paused(first,()->{events.cancel(event);return "ok";},eventLock());awaitPaused();login(owner);events.registrationAction(event,first,Map.of("action","CONFIRM_PAYMENT"));db.release();assertEquals("ok",request.get(10,TimeUnit.SECONDS));
        var row=db.one("SELECT * FROM registrations WHERE event_id=? AND user_id=?",event,first);assertEquals("CANCELLED",row.get("status"));assertEquals("REFUND_DUE",row.get("payment_status"));assertNotNull(row.get("paid_at"));
    }
    @RepeatedTest(5) void concurrentRefundIsRecordedOnce()throws Exception{
        long event=event(2);login(first);events.join(event,Map.of());login(owner);events.registrationAction(event,first,Map.of("action","CONFIRM_PAYMENT"));login(first);events.cancel(event);
        Future<Object> request=paused(owner,()->{events.registrationAction(event,first,Map.of("action","REFUNDED","note","실제 반환 완료"));return "ok";},eventLock());awaitPaused();login(owner);events.registrationAction(event,first,Map.of("action","REFUNDED","note","실제 반환 완료"));db.release();assertInstanceOf(ResponseStatusException.class,request.get(10,TimeUnit.SECONDS));
        assertEquals(1,number("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type='REFUNDED'",first));assertEquals(1,number("SELECT COUNT(*) n FROM audit_logs WHERE action='REFUNDED'"));
    }
    @RepeatedTest(5) void overlappingReminderJobsDoNotNotifyTwice()throws Exception{
        long event=event(2);login(first);events.join(event,Map.of());Future<Object> request=paused(owner,()->events.sendPaymentReminders(),eventLock());awaitPaused();assertEquals(1,events.sendPaymentReminders());db.release();assertEquals(0,request.get(10,TimeUnit.SECONDS));
        assertEquals(1,number("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type='PAYMENT_REMINDER'",first));
    }
    @RepeatedTest(5) void overlappingRecurrenceJobsCreateOneSetOfOccurrences()throws Exception{
        long rule=db.insert("INSERT INTO recurrence_rules(club_id,title,sport,location,day_of_week,start_time,duration_minutes,capacity,weeks_ahead) VALUES(?,'정기 운동','BADMINTON','체육관',2,'20:00:00',120,20,4)",club);
        Future<Object> request=paused(owner,()->events.generateRecurrences(),eventLock());awaitPaused();assertEquals(4,events.generateRecurrences());db.release();assertEquals(0,request.get(10,TimeUnit.SECONDS));assertEquals(4,number("SELECT COUNT(*) n FROM events WHERE recurrence_id=?",rule));
    }
    static class GatedDb extends Db{
        volatile Predicate<String> match=sql->false;volatile CountDownLatch waiting=new CountDownLatch(1);volatile CountDownLatch proceed=new CountDownLatch(1);AtomicBoolean used=new AtomicBoolean();
        GatedDb(JdbcTemplate jdbc){super(jdbc);}void arm(Predicate<String> filter){match=filter;waiting=new CountDownLatch(1);proceed=new CountDownLatch(1);used.set(false);}void release(){proceed.countDown();}
        @Override public Map<String,Object> one(String sql,Object...args){if(Thread.currentThread().getName().equals("paused-event-request")&&match.test(sql)&&used.compareAndSet(false,true)){waiting.countDown();try{if(!proceed.await(8,TimeUnit.SECONDS))throw new IllegalStateException("test gate timed out");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}}return super.one(sql,args);}
    }
}
