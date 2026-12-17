package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Registration capacity and all finance mutations are serialized on the event row. */
@Service
public class EventService {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(EventService.class);
    private final Db db;
    private final Access access;
    private final Activity activity;
    private final Clock clock;
    private static final Set<String> SPORTS = Set.of("BADMINTON", "FUTSAL", "TENNIS", "BASKETBALL", "RUNNING", "VOLLEYBALL", "OTHER");

    public EventService(Db db, Access access, Activity activity, Clock clock) {
        this.db = db; this.access = access; this.activity = activity; this.clock = clock;
    }
    private LocalDateTime now() { return LocalDateTime.now(clock); }
    private static long id(Map<String,Object> row, String key) { return ((Number) row.get(key)).longValue(); }
    private static String str(Map<String,Object> row, String key) { return Objects.toString(row.get(key), ""); }
    private static LocalDateTime time(Map<String,Object> row, String key) {
        Object value = row.get(key);
        if (value == null || value.toString().isBlank()) return null;
        if (value instanceof LocalDateTime dateTime) return dateTime;
        if (value instanceof java.sql.Timestamp timestamp) return timestamp.toLocalDateTime();
        return LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }
    private static BigDecimal money(Object value, String label) {
        try {
            BigDecimal amount = new BigDecimal(Objects.toString(value, "0"));
            require(amount.signum() >= 0 && amount.compareTo(new BigDecimal("100000000")) <= 0 && amount.stripTrailingZeros().scale() <= 0, label + "은 0~1억 원의 정수여야 합니다.");
            return amount.setScale(0);
        } catch (NumberFormatException e) { throw bad(label + "을 확인해 주세요."); }
    }
    private static int integer(Object value, int fallback, int min, int max, String label) {
        if (value == null || value.toString().isBlank()) return fallback;
        try {
            int n = Integer.parseInt(value.toString());
            require(n >= min && n <= max, label + "은 " + min + "~" + max + " 범위여야 합니다."); return n;
        } catch (NumberFormatException e) { throw bad(label + "은 정수여야 합니다."); }
    }
    private static String text(Object value, int max, String label, boolean required) {
        String text = Objects.toString(value, "").trim();
        require((!required || !text.isBlank()) && text.length() <= max, label + "을 확인해 주세요. (최대 " + max + "자)"); return text;
    }
    private static LocalDateTime date(Object value, String label, boolean required) {
        if (value == null || value.toString().isBlank()) { require(!required, label + "이 필요합니다."); return null; }
        try { return LocalDateTime.parse(value.toString()); }
        catch (RuntimeException e) { throw bad(label + "은 날짜와 시간 형식이어야 합니다."); }
    }
    private static boolean bool(Object value, boolean fallback) {
        if (value == null) return fallback;
        require(value instanceof Boolean, "선택 값은 true 또는 false여야 합니다."); return (Boolean)value;
    }
    private static org.springframework.web.server.ResponseStatusException bad(String message) {
        return new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, message);
    }
    private static void require(boolean condition, String message) { if (!condition) throw bad(message); }
    private Map<String,Object> event(long eventId, boolean lock) {
        if (!lock) return db.one("SELECT * FROM events WHERE id=?",eventId);
        // club_id is immutable: identify the parent, then use the same lock order as
        // leave/expel/settings/matching. Never acquire an event before its club.
        long clubId=id(db.one("SELECT club_id FROM events WHERE id=?",eventId),"club_id");
        access.lockClub(clubId);
        return db.one("SELECT * FROM events WHERE id=? FOR UPDATE",eventId);
    }
    private Map<String,Object> activeClub(long clubId, boolean lock) {
        Map<String,Object> club = lock ? access.lockClub(clubId) : db.one("SELECT * FROM clubs WHERE id=?",clubId);
        require("ACTIVE".equals(str(club,"status")), "정지되었거나 폐쇄된 클럽입니다."); return club;
    }
    private void openFuture(Map<String,Object> event) {
        require("OPEN".equals(str(event,"status")), "모집 중인 운동만 변경할 수 있습니다.");
        require(time(event,"starts_at").isAfter(now()), "이미 시작한 운동입니다.");
    }
    private boolean staff(long clubId, Actor actor) {
        Map<String,Object> membership = access.member(clubId, actor);
        return Set.of("OWNER","STAFF").contains(str(membership,"role"));
    }
    private String link(long eventId) { return "#/events/" + eventId; }
    private void notifyEventMembers(long eventId, String type, String title, String body) {
        for (var row : db.all("SELECT user_id FROM registrations WHERE event_id=? AND status IN ('CONFIRMED','WAITLIST')", eventId))
            activity.notify(id(row,"user_id"), type, title, body, link(eventId));
    }
    public List<Map<String,Object>> list(Long clubId) {
        Actor actor = access.current();
        List<Map<String,Object>> rows;
        if (clubId != null) {
            access.member(clubId, actor);
            rows = db.all("SELECT e.*, (SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='CONFIRMED') confirmed_count, (SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='WAITLIST') waitlist_count FROM events e WHERE e.club_id=? ORDER BY e.starts_at DESC", clubId);
        } else {
            rows = db.all("SELECT e.*, c.name club_name, (SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='CONFIRMED') confirmed_count, (SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='WAITLIST') waitlist_count FROM events e JOIN clubs c ON c.id=e.club_id JOIN memberships m ON m.club_id=e.club_id WHERE m.user_id=? AND m.status='ACTIVE' AND c.status='ACTIVE' AND e.ends_at>=? ORDER BY e.starts_at", actor.id(), now());
        }
        for (var row : rows) stripBank(row);
        return rows;
    }
    private void stripBank(Map<String,Object> row) { row.remove("bank_name"); row.remove("bank_account"); row.remove("bank_holder"); }
    public Map<String,Object> detail(long eventId) {
        Actor actor = access.current(); Map<String,Object> event = event(eventId, false);
        boolean staff = staff(id(event,"club_id"), actor);
        Map<String,Object> mine = db.maybe("SELECT * FROM registrations WHERE event_id=? AND user_id=?", eventId, actor.id());
        if (!staff && (mine == null || !"CONFIRMED".equals(str(mine,"status")))) stripBank(event);
        String columns = staff ? "r.*, u.name, u.name user_name" : "r.id,r.event_id,r.user_id,r.status,r.attendance,r.lesson,r.created_at,u.name,u.name user_name";
        List<Map<String,Object>> registrations = db.all("SELECT " + columns + " FROM registrations r JOIN app_users u ON u.id=r.user_id WHERE r.event_id=? ORDER BY CASE WHEN r.status='CONFIRMED' THEN 0 WHEN r.status='WAITLIST' THEN 1 ELSE 2 END,r.created_at,r.id", eventId);
        List<Map<String,Object>> assignments = db.all("SELECT a.*,u.name,u.name user_name FROM assignments a JOIN app_users u ON u.id=a.user_id WHERE a.event_id=?"+("BASKETBALL".equals(str(event,"sport"))?"":" AND a.round_no=1")+" ORDER BY a.round_no,a.resource_label,a.category,a.side,a.id", eventId);
        Map<String,Object> result = new LinkedHashMap<>(); result.put("event",event); result.put("registrations",registrations); result.put("mine",mine); result.put("staff",staff); result.put("assignments",assignments); result.put("spaces",EventSpaces.rows(db,event)); return result;
    }

    private Map<String,Object> validatedEvent(Map<String,Object> input, Map<String,Object> defaults) {
        Map<String,Object> value = new HashMap<>(defaults); value.putAll(input);
        value.put("title",text(value.get("title"),150,"운동 제목",true));
        String sport = text(value.get("sport"),30,"종목",true); require(SPORTS.contains(sport),"지원하는 운동 종목을 선택해 주세요."); value.put("sport",sport);
        value.put("location",text(value.get("location"),200,"운동 장소",true));
        LocalDateTime start=date(value.get("starts_at"),"시작 시각",true), end=date(value.get("ends_at"),"종료 시각",true);
        require(start.isAfter(now()),"운동 시작 시각은 현재보다 이후여야 합니다."); require(end.isAfter(start) && !end.isAfter(start.plusDays(2)),"운동 종료 시각은 시작 후 48시간 이내여야 합니다.");
        LocalDateTime cancel=date(value.get("cancel_until"),"취소 마감",false), promotion=date(value.get("promotion_until"),"대기자 자동 확정 마감",false), due=date(value.get("payment_due"),"입금 기한",false);
        if (cancel==null) cancel=start.minusHours(2); if (promotion==null) promotion=start.minusHours(2); if (due==null) due=start;
        require(!cancel.isAfter(start) && !promotion.isAfter(start) && !due.isAfter(start),"참석 취소·대기자 자동 확정·입금 마감은 운동 시작 이후일 수 없습니다.");
        require(due.isAfter(now()),"입금 기한은 현재보다 이후여야 합니다.");
        value.put("starts_at",start);value.put("ends_at",end);value.put("cancel_until",cancel);value.put("promotion_until",promotion);value.put("payment_due",due);
        value.put("capacity",integer(value.get("capacity"),20,1,1000,"모집 정원"));value.put("courts",integer(value.get("courts"),1,1,50,"코트 수"));value.put("court_capacity",integer(value.get("court_capacity"),EventSpaces.defaultCapacity(sport),0,1000,"공간 정원"));value.put("payment_hours",integer(value.get("payment_hours"),24,1,720,"입금 유예 시간"));
        value.put("fee",money(value.get("fee"),"참가비"));value.put("lesson_fee",money(value.get("lesson_fee"),"레슨 추가비"));
        require(((BigDecimal)value.get("fee")).add((BigDecimal)value.get("lesson_fee")).compareTo(new BigDecimal("100000000"))<=0,"참가비와 레슨비 합계는 1억 원 이하여야 합니다.");
        return value;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> create(long clubId, Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> club=activeClub(clubId,true);access.staff(clubId,actor);
        Map<String,Object> event=validatedEvent(input,Map.of("sport",str(club,"sport"),"location",str(club,"venue")));
        requireBank(club,event.get("fee"),event.get("lesson_fee"));
        long eventId=insertEvent(clubId,null,event,club);
        activity.audit(clubId,actor,"EVENT_CREATE",Long.toString(eventId),str(event,"title")); return Map.of("id",eventId);
    }
    private void requireBank(Map<String,Object> club,Object fee,Object lessonFee) {
        if(money(fee,"참가비").add(money(lessonFee,"레슨비")).signum()>0)
            require(!str(club,"bank_name").isBlank() && !str(club,"bank_account").isBlank() && !str(club,"bank_holder").isBlank(),"유료 운동을 등록하려면 클럽 설정에서 은행·계좌번호·예금주를 먼저 등록해 주세요.");
    }
    private long insertEvent(long clubId, Long recurrenceId, Map<String,Object> e, Map<String,Object> club) {
        long eventId=db.insert("INSERT INTO events(club_id,recurrence_id,title,sport,location,starts_at,ends_at,capacity,fee,lesson_fee,courts,court_capacity,cancel_until,promotion_until,payment_due,payment_hours,status,bank_name,bank_account,bank_holder,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",clubId,recurrenceId,e.get("title"),e.get("sport"),e.get("location"),e.get("starts_at"),e.get("ends_at"),e.get("capacity"),e.get("fee"),e.get("lesson_fee"),e.get("courts"),e.get("court_capacity"),e.get("cancel_until"),e.get("promotion_until"),e.get("payment_due"),e.get("payment_hours"),"OPEN",club.get("bank_name"),club.get("bank_account"),club.get("bank_holder"),now());
        EventSpaces.initialize(db,eventId,str(e,"sport"),((Number)e.get("courts")).intValue(),((Number)e.get("court_capacity")).intValue());
        return eventId;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void update(long eventId, Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);long clubId=id(event,"club_id");access.staff(clubId,actor);activeClub(clubId,false);openFuture(event);
        Map<String,Object> changed=validatedEvent(input,event);
        int confirmed=((Number)db.one("SELECT COUNT(*) total FROM registrations WHERE event_id=? AND status='CONFIRMED'",eventId).get("total")).intValue();
        require((Integer)changed.get("capacity")>=confirmed,"참석 확정 인원보다 정원을 줄일 수 없습니다.");
        boolean hasEntries=((Number)db.one("SELECT COUNT(*) total FROM registrations WHERE event_id=? AND status IN ('CONFIRMED','WAITLIST')",eventId).get("total")).intValue()>0;
        if(hasEntries) require(money(event.get("fee"),"참가비").compareTo((BigDecimal)changed.get("fee"))==0 && money(event.get("lesson_fee"),"레슨비").compareTo((BigDecimal)changed.get("lesson_fee"))==0,"신청자가 있는 운동의 요금은 변경할 수 없습니다. 새 운동을 만들어 주세요.");
        boolean allocationChanged=!Objects.equals(str(event,"sport"),str(changed,"sport")) || ((Number)event.get("courts")).intValue()!=(Integer)changed.get("courts") || ((Number)event.get("court_capacity")).intValue()!=(Integer)changed.get("court_capacity");
        if(allocationChanged) EventSpaces.replaceLegacy(db,event,changed);
        db.update("UPDATE events SET title=?,sport=?,location=?,starts_at=?,ends_at=?,capacity=?,fee=?,lesson_fee=?,courts=?,court_capacity=?,cancel_until=?,promotion_until=?,payment_due=?,payment_hours=? WHERE id=?",changed.get("title"),changed.get("sport"),changed.get("location"),changed.get("starts_at"),changed.get("ends_at"),changed.get("capacity"),changed.get("fee"),changed.get("lesson_fee"),changed.get("courts"),changed.get("court_capacity"),changed.get("cancel_until"),changed.get("promotion_until"),changed.get("payment_due"),changed.get("payment_hours"),eventId);
        db.update("UPDATE registrations SET due_at=CASE WHEN due_at>? THEN ? ELSE due_at END WHERE event_id=? AND status='CONFIRMED' AND payment_status IN ('UNPAID','RECHECK')",changed.get("payment_due"),changed.get("payment_due"),eventId);
        notifyEventMembers(eventId,"EVENT_CHANGED","운동 일정이 변경되었습니다",str(changed,"title")+"의 변경 내용을 확인해 주세요.");
        activity.audit(clubId,actor,"EVENT_UPDATE",Long.toString(eventId),"운동 정보 변경"+(allocationChanged?" / 공간 설정 변경":""));promote(eventId);
    }
    private LocalDateTime paymentDue(Map<String,Object> event, boolean promoted) {
        LocalDateTime deadline=now().plusHours(((Number)event.get("payment_hours")).longValue());
        LocalDateTime cap=promoted?time(event,"starts_at"):time(event,"payment_due");
        if(cap==null || !cap.isAfter(now())) cap=time(event,"starts_at"); return deadline.isBefore(cap)?deadline:cap;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> join(long eventId, Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);long clubId=id(event,"club_id");access.member(clubId,actor);activeClub(clubId,false);openFuture(event);
        boolean lesson=bool(input.get("lesson"),false);Map<String,Object> previous=db.maybe("SELECT * FROM registrations WHERE event_id=? AND user_id=?",eventId,actor.id());
        if(previous!=null){require("CANCELLED".equals(str(previous,"status")),"이미 신청한 운동입니다.");require(Set.of("UNPAID","RECHECK").contains(str(previous,"payment_status")),"이전 이체·환불 처리가 남아 있습니다. 운영진에게 재신청을 문의해 주세요.");}
        // Fill earlier waiters first so a new applicant can never jump the queue.
        promote(eventId);
        int count=((Number)db.one("SELECT COUNT(*) total FROM registrations WHERE event_id=? AND status='CONFIRMED'",eventId).get("total")).intValue();
        boolean earlierWaiting=((Number)db.one("SELECT COUNT(*) total FROM registrations r JOIN memberships m ON m.user_id=r.user_id AND m.club_id=? JOIN app_users u ON u.id=r.user_id WHERE r.event_id=? AND r.status='WAITLIST' AND m.status='ACTIVE' AND u.enabled=TRUE",clubId,eventId).get("total")).intValue()>0;
        String status=count<((Number)event.get("capacity")).intValue() && !earlierWaiting?"CONFIRMED":"WAITLIST";
        BigDecimal amount=money(event.get("fee"),"참가비").add(lesson?money(event.get("lesson_fee"),"레슨비"):BigDecimal.ZERO);
        LocalDateTime due="CONFIRMED".equals(status)?paymentDue(event,false):null;
        if(previous==null) db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,due_at,attendance,lesson,created_at) VALUES(?,?,?,?,?,?,?,?,?)",eventId,actor.id(),status,"UNPAID",amount,due,"UNCHECKED",lesson,now());
        else db.update("UPDATE registrations SET status=?,payment_status='UNPAID',amount=?,due_at=?,payer_name=NULL,reported_amount=NULL,paid_at=NULL,checked_by=NULL,attendance='UNCHECKED',attendance_note='',lesson=?,reminded_at=NULL,created_at=? WHERE id=?",status,amount,due,lesson,now(),id(previous,"id"));
        activity.notify(actor.id(),"ATTENDANCE","CONFIRMED".equals(status)?"운동 참석이 확정되었습니다":"대기자로 등록되었습니다",str(event,"title")+("CONFIRMED".equals(status)?" · 입금 안내를 확인해 주세요.":" · 자동 확정 마감 전 빈자리가 생기면 대기 신청 순서대로 참석이 확정됩니다."),link(eventId));
        log.info("운동 참석 신청: event={} user={} 결과={}",eventId,actor.id(),status);
        return Map.of("status",status);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void cancel(long eventId) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);access.member(id(event,"club_id"),actor);
        require("OPEN".equals(str(event,"status")),"취소할 수 없는 운동입니다.");
        Map<String,Object> registration=db.one("SELECT * FROM registrations WHERE event_id=? AND user_id=?",eventId,actor.id());
        require(!"CANCELLED".equals(str(registration,"status")),"이미 취소한 신청입니다.");
        require(time(event,"starts_at").isAfter(now()),"이미 시작한 운동입니다.");
        require("WAITLIST".equals(str(registration,"status")) || !now().isAfter(time(event,"cancel_until")),"참석 취소 마감이 지났습니다. 운영진에게 문의해 주세요.");
        cancelRegistration(event,registration,"회원이 참석 취소");
        activity.audit(id(event,"club_id"),actor,"REGISTRATION_CANCEL",Long.toString(id(registration,"id")),"회원 참석 취소");
        log.info("운동 참석 취소: event={} user={}",eventId,actor.id());promote(eventId);
    }
    private void cancelRegistration(Map<String,Object> event,Map<String,Object> registration,String reason) {
        long eventId=id(event,"id");String status=str(registration,"payment_status");String next="CONFIRMED".equals(status)&&money(registration.get("amount"),"참가비").signum()>0?"REFUND_DUE":status;
        db.update("UPDATE registrations SET status='CANCELLED',payment_status=?,due_at=NULL WHERE id=?",next,id(registration,"id"));
        db.update("DELETE FROM assignments WHERE event_id=? AND user_id=?",eventId,id(registration,"user_id"));
        if(Set.of("REFUND_DUE","REQUESTED").contains(next)) activity.staff(id(event,"club_id"),"PAYMENT_REVIEW","취소 회원의 이체·환불 확인이 필요합니다",reason+" · 이체 신고와 기존 입금 내역을 확인해 주세요.",link(eventId));
        activity.notify(id(registration,"user_id"),"ATTENDANCE_CANCELLED","운동 참석이 취소되었습니다",str(event,"title")+("REFUND_DUE".equals(next)?" · 환불은 운영진이 별도로 처리합니다.":""),link(eventId));
    }
    /** Called inside leave/expel transactions as well as registration mutations. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void promote(long eventId) {
        Map<String,Object> event=event(eventId,true);
        if(!"OPEN".equals(str(event,"status")) || !time(event,"starts_at").isAfter(now()) || now().isAfter(time(event,"promotion_until"))) return;
        Map<String,Object> club=db.one("SELECT status FROM clubs WHERE id=?",id(event,"club_id"));if(!"ACTIVE".equals(str(club,"status"))) return;
        int count=((Number)db.one("SELECT COUNT(*) total FROM registrations WHERE event_id=? AND status='CONFIRMED'",eventId).get("total")).intValue();
        int slots=((Number)event.get("capacity")).intValue()-count;if(slots<=0)return;
        List<Map<String,Object>> waiting=db.all("SELECT r.* FROM registrations r JOIN memberships m ON m.user_id=r.user_id AND m.club_id=? JOIN app_users u ON u.id=r.user_id WHERE r.event_id=? AND r.status='WAITLIST' AND m.status='ACTIVE' AND u.enabled=TRUE ORDER BY r.created_at,r.id",id(event,"club_id"),eventId);
        for(var row:waiting){if(slots--<=0)break;log.info("대기자 승급: event={} user={}",eventId,id(row,"user_id"));db.update("UPDATE registrations SET status='CONFIRMED',due_at=?,reminded_at=NULL WHERE id=?",paymentDue(event,true),id(row,"id"));activity.notify(id(row,"user_id"),"WAITLIST_PROMOTED","대기에서 참석 확정으로 변경되었습니다",str(event,"title")+" · 새 입금 기한을 확인해 주세요.",link(eventId));}
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void reportPayment(long eventId,Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);long clubId=id(event,"club_id");access.member(clubId,actor);activeClub(clubId,false);
        require(!"CANCELLED".equals(str(event,"status")),"취소된 운동의 이체 내역은 운영진에게 문의해 주세요.");
        Map<String,Object> registration=db.one("SELECT * FROM registrations WHERE event_id=? AND user_id=?",eventId,actor.id());
        require("CONFIRMED".equals(str(registration,"status")),"참석 확정 후 이체 완료를 알릴 수 있습니다.");
        require(money(registration.get("amount"),"참가비").signum()>0,"무료 운동은 이체 신고가 필요하지 않습니다.");
        require(Set.of("UNPAID","RECHECK").contains(str(registration,"payment_status")),"이미 확인 요청했거나 입금 처리가 완료되었습니다.");
        String payer=text(input.get("payer_name"),60,"입금자명",true);BigDecimal amount=money(input.get("amount"),"이체 금액");require(amount.signum()>0,"이체 금액은 0원보다 커야 합니다.");
        db.update("UPDATE registrations SET payment_status='REQUESTED',payer_name=?,reported_amount=?,reminded_at=NULL WHERE id=?",payer,amount,id(registration,"id"));
        activity.staff(clubId,"PAYMENT_REQUEST","입금 확인 요청이 도착했습니다",actor.name()+" / 입금자 "+payer+" / "+amount.toPlainString()+"원 · 통장에서 직접 확인해 주세요.",link(eventId));
        activity.audit(clubId,actor,"PAYMENT_REPORTED",Long.toString(id(registration,"id")),"이체 신고 "+amount.toPlainString()+"원");
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void registrationAction(long eventId,long userId,Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);long clubId=id(event,"club_id");access.staff(clubId,actor);
        Map<String,Object> registration=db.one("SELECT * FROM registrations WHERE event_id=? AND user_id=?",eventId,userId);
        String action=text(input.get("action"),40,"처리 종류",true),note=text(input.get("note"),500,"처리 메모",false),payment=str(registration,"payment_status");
        switch(action){
            case "CONFIRM_PAYMENT" -> {
                require(Set.of("UNPAID","REQUESTED","RECHECK").contains(payment),"이미 확인되었거나 환불 처리 중입니다.");
                require(!"WAITLIST".equals(str(registration,"status")),"대기자는 입금 확인할 수 없습니다.");
                require(money(registration.get("amount"),"참가비").signum()>0,"참가비가 없는 운동입니다.");
                if("REQUESTED".equals(payment)) require(money(registration.get("reported_amount"),"신고 금액").compareTo(money(registration.get("amount"),"참가비"))==0,"신고 금액이 참가비와 다릅니다. 재확인 요청 후 정확한 금액으로 다시 신고해 주세요.");
                boolean cancelled="CANCELLED".equals(str(registration,"status")) || "CANCELLED".equals(str(event,"status"));
                db.update("UPDATE registrations SET payment_status=?,paid_at=?,checked_by=?,attendance_note=COALESCE(attendance_note,'') WHERE id=?",cancelled?"REFUND_DUE":"CONFIRMED",now(),actor.id(),id(registration,"id"));
                activity.notify(userId,"PAYMENT_CONFIRMED","입금이 확인되었습니다",str(event,"title")+(cancelled?" · 취소 건으로 환불 처리 예정입니다.":" · 운영진이 계좌이체를 확인했습니다."),link(eventId));
            }
            case "RECHECK" -> {
                require(Set.of("UNPAID","REQUESTED","RECHECK","CONFIRMED").contains(payment),"환불 처리 중인 내역은 재확인으로 변경할 수 없습니다.");require(!note.isBlank(),"재확인 사유를 입력해 주세요.");
                db.update("UPDATE registrations SET payment_status='RECHECK',paid_at=NULL,checked_by=?,reminded_at=NULL WHERE id=?",actor.id(),id(registration,"id"));
                activity.notify(userId,"PAYMENT_RECHECK","입금 내역 재확인이 필요합니다",str(event,"title")+" · "+note,link(eventId));
            }
            case "REFUNDED" -> {
                require("REFUND_DUE".equals(payment),"환불 대기 상태만 환불 완료로 처리할 수 있습니다.");require(!note.isBlank(),"실제 환불 결과를 메모로 남겨 주세요.");
                db.update("UPDATE registrations SET payment_status='REFUNDED',checked_by=?,refunded_at=? WHERE id=?",actor.id(),now(),id(registration,"id"));activity.notify(userId,"REFUNDED","환불 완료로 처리되었습니다",str(event,"title")+" · "+note,link(eventId));
            }
            case "ATTENDANCE" -> {
                require("CONFIRMED".equals(str(registration,"status")),"참석 확정 회원만 출석을 기록할 수 있습니다.");require(!"CANCELLED".equals(str(event,"status")),"취소된 운동의 출석을 기록할 수 없습니다.");
                String attendance=text(input.get("attendance"),20,"출석 상태",true);require(Set.of("PRESENT","ABSENT","NOSHOW","UNCHECKED").contains(attendance),"올바른 출석 상태를 선택해 주세요.");
                if("NOSHOW".equals(attendance)){require(!now().isBefore(time(event,"ends_at")),"노쇼는 운동 종료 후 기록할 수 있습니다.");require(!note.isBlank(),"노쇼 사유를 기록해 주세요.");}
                db.update("UPDATE registrations SET attendance=?,attendance_note=? WHERE id=?",attendance,note,id(registration,"id"));
                if(Set.of("ABSENT","NOSHOW").contains(attendance))db.update("DELETE FROM assignments WHERE event_id=? AND user_id=?",eventId,userId);
                // 불참·노쇼로 '바뀐' 경우에만 본인에게 알립니다. 같은 상태를 다시 저장해도 알림이 중복되지 않습니다.
                if(Set.of("ABSENT","NOSHOW").contains(attendance)&&!attendance.equals(str(registration,"attendance"))){
                    String[] notice=attendanceNotice(attendance,str(event,"title"),note);activity.notify(userId,"ATTENDANCE_"+attendance,notice[0],notice[1],link(eventId));
                }
            }
            default -> throw bad("지원하지 않는 처리입니다.");
        }
        activity.audit(clubId,actor,action,Long.toString(id(registration,"id")),"회원 #"+userId+" / 이전 입금 상태 "+payment+" / "+note);
    }
    /** 불참·노쇼 알림 문구. 시연 데이터도 같은 문구를 쓰도록 한곳에 둡니다. */
    public static String[] attendanceNotice(String attendance,String eventTitle,String note){
        boolean noShow="NOSHOW".equals(attendance);
        String title=noShow?"노쇼로 기록되었습니다":"불참으로 기록되었습니다";
        String body=eventTitle+(noShow?" · 연락 없이 참석하지 않은 것으로 운영진이 기록했습니다.":" · 운영진이 이번 운동을 불참으로 기록했습니다.")+(note==null||note.isBlank()?"":" (사유: "+note+")")+" 잘못 기록됐다면 운영진에게 문의해 주세요.";
        return new String[]{title,Names.truncate(body,1000)};
    }
    /** Records only new paid/free check-ins; repeating the request never overwrites a decision. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> bulkAttendance(long eventId,Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> e=event(eventId,true);long clubId=id(e,"club_id");access.staff(clubId,actor);
        require(!"CANCELLED".equals(str(e,"status")),"취소된 운동의 출석을 기록할 수 없습니다.");
        String attendance=text(input.getOrDefault("attendance","PRESENT"),20,"출석 상태",true);
        require("PRESENT".equals(attendance),"일괄 출석은 출석(PRESENT) 처리만 지원합니다.");
        String note=text(input.get("note"),500,"출석 메모",false);
        Set<Long> selected=null;
        if(input.containsKey("user_ids")){
            require(input.get("user_ids") instanceof List<?>,"선택한 회원 목록을 배열로 보내 주세요.");
            List<?> raw=(List<?>)input.get("user_ids");require(raw.size()<=1000,"회원은 한 번에 1,000명까지 선택할 수 있습니다.");selected=new LinkedHashSet<>();
            for(Object value:raw){
                try{long userId=new BigDecimal(Objects.toString(value,"")).longValueExact();require(userId>0,"올바른 회원 번호를 선택해 주세요.");selected.add(userId);}
                catch(NumberFormatException|ArithmeticException error){throw bad("올바른 회원 번호를 선택해 주세요.");}
            }
        }
        List<Map<String,Object>> registrations=db.all("SELECT r.*,m.status membership_status,u.enabled account_enabled FROM registrations r JOIN app_users u ON u.id=r.user_id LEFT JOIN memberships m ON m.club_id=? AND m.user_id=r.user_id WHERE r.event_id=? ORDER BY r.id",clubId,eventId);
        Map<Long,Map<String,Object>> byUser=new LinkedHashMap<>();for(var row:registrations)byUser.put(id(row,"user_id"),row);
        if(selected==null){selected=new LinkedHashSet<>();for(var row:registrations)if("CONFIRMED".equals(str(row,"status")))selected.add(id(row,"user_id"));}
        int changed=0;List<Long> changedUsers=new ArrayList<>();
        for(long userId:selected){
            var row=byUser.get(userId);
            if(row==null || !"CONFIRMED".equals(str(row,"status")) || !"UNCHECKED".equals(str(row,"attendance"))
                    || !"ACTIVE".equals(str(row,"membership_status")) || !Db.flag(row,"account_enabled")
                    || (money(row.get("amount"),"참가비").signum()!=0 && !"CONFIRMED".equals(str(row,"payment_status"))))continue;
            int updated=db.update("UPDATE registrations SET attendance='PRESENT',attendance_note=CASE WHEN ?='' THEN attendance_note ELSE ? END WHERE id=? AND status='CONFIRMED' AND attendance='UNCHECKED' AND (amount=0 OR payment_status='CONFIRMED')",note,note,id(row,"id"));
            if(updated>0){changed++;changedUsers.add(userId);}
        }
        int skipped=selected.size()-changed;
        if(changed>0)activity.audit(clubId,actor,"ATTENDANCE_BULK","event:"+eventId,Names.truncate("출석 "+changed+"명 / 제외 "+skipped+"명 / 대상 "+changedUsers+" / "+note,2000));
        log.info("출석 일괄 처리: event={} 출석={}명 건너뜀={}명",eventId,changed,skipped);
        return Map.of("updated",changed,"changed",changed,"skipped",skipped,"attendance","PRESENT");
    }

    /** Club owner closure keeps historic finance rows and cancels every unfinished scheduled event. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int cancelUpcomingForClosure(long clubId,Actor actor) {
        access.lockClub(clubId);access.owner(clubId,actor);int cancelled=0;
        for(var item:db.all("SELECT id FROM events WHERE club_id=? AND status='OPEN' AND ends_at>? ORDER BY id",clubId,now())){
            Map<String,Object> e=event(id(item,"id"),true);
            if(!"OPEN".equals(str(e,"status")) || !time(e,"ends_at").isAfter(now()))continue;
            db.update("UPDATE events SET status='CANCELLED' WHERE id=?",id(e,"id"));
            for(var row:db.all("SELECT * FROM registrations WHERE event_id=? AND status IN ('CONFIRMED','WAITLIST') ORDER BY id",id(e,"id")))cancelRegistration(e,row,"클럽 폐쇄");
            db.update("UPDATE registrations SET payment_status='REFUND_DUE' WHERE event_id=? AND payment_status='CONFIRMED' AND amount>0",id(e,"id"));
            db.update("DELETE FROM assignments WHERE event_id=?",id(e,"id"));cancelled++;
        }
        return cancelled;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void close(long eventId,Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> event=event(eventId,true);long clubId=id(event,"club_id");access.staff(clubId,actor);
        require("OPEN".equals(str(event,"status")),"이미 종료되었거나 취소된 운동입니다.");String action=text(input.get("action"),20,"처리 종류",true);
        if("CANCEL".equals(action)){
            db.update("UPDATE events SET status='CANCELLED' WHERE id=?",eventId);
            for(var row:db.all("SELECT * FROM registrations WHERE event_id=? AND status IN ('CONFIRMED','WAITLIST')",eventId)) cancelRegistration(event,row,"운동 취소");
            db.update("DELETE FROM assignments WHERE event_id=?",eventId);
        }else if("COMPLETE".equals(action)){
            require(!now().isBefore(time(event,"ends_at")),"운동 종료 시각이 지난 후 완료할 수 있습니다.");db.update("UPDATE events SET status='COMPLETED' WHERE id=?",eventId);
            notifyEventMembers(eventId,"EVENT_COMPLETED","운동이 종료되었습니다",str(event,"title"));
        }else throw bad("CANCEL 또는 COMPLETE를 선택해 주세요.");
        activity.audit(clubId,actor,"EVENT_"+action,Long.toString(eventId),str(event,"title"));
    }

    public List<Map<String,Object>> recurrences(long clubId) { access.staff(clubId,access.current());return db.all("SELECT * FROM recurrence_rules WHERE club_id=? ORDER BY created_at DESC",clubId); }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> createRecurrence(long clubId,Map<String,Object> input) {
        Actor actor=access.current();Map<String,Object> club=activeClub(clubId,true);access.staff(clubId,actor);
        String title=text(input.get("title"),150,"정기 운동 제목",true),sport=text(input.getOrDefault("sport",club.get("sport")),30,"종목",true),location=text(input.getOrDefault("location",club.get("venue")),200,"장소",true);require(SPORTS.contains(sport),"지원하는 종목을 선택해 주세요.");
        LocalTime start;try{start=LocalTime.parse(Objects.toString(input.get("start_time"),""));}catch(RuntimeException e){throw bad("시작 시간을 확인해 주세요.");}
        int day=integer(input.get("day_of_week"),0,1,7,"요일"),duration=integer(input.get("duration_minutes"),120,15,1440,"운동 시간"),capacity=integer(input.get("capacity"),20,1,1000,"정원"),courts=integer(input.get("courts"),1,1,50,"코트 수"),courtCapacity=integer(input.get("court_capacity"),EventSpaces.defaultCapacity(sport),0,1000,"공간 정원"),paymentHours=integer(input.get("payment_hours"),24,1,720,"입금 유예 시간"),cancelHours=integer(input.get("cancel_hours"),2,0,720,"취소 마감 시간"),promotionHours=integer(input.get("promotion_hours"),2,0,720,"대기자 자동 확정 마감 시간"),weeks=integer(input.get("weeks_ahead"),4,1,12,"미리 생성할 주 수");
        BigDecimal fee=money(input.get("fee"),"참가비"),lessonFee=money(input.get("lesson_fee"),"레슨 추가비");require(fee.add(lessonFee).compareTo(new BigDecimal("100000000"))<=0,"참가비와 레슨비 합계는 1억 원 이하여야 합니다.");
        requireBank(club,fee,lessonFee);
        long ruleId=db.insert("INSERT INTO recurrence_rules(club_id,title,sport,location,day_of_week,start_time,duration_minutes,capacity,fee,lesson_fee,courts,court_capacity,payment_hours,cancel_hours,promotion_hours,weeks_ahead,active,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",clubId,title,sport,location,day,start,duration,capacity,fee,lessonFee,courts,courtCapacity,paymentHours,cancelHours,promotionHours,weeks,true,now());
        int created=generateRule(ruleId);activity.audit(clubId,actor,"RECURRENCE_CREATE",Long.toString(ruleId),title+" / "+created+"개 생성");return Map.of("id",ruleId,"created",created);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void toggleRecurrence(long clubId,long ruleId,Map<String,Object> input) {
        Actor actor=access.current();boolean active=bool(input.get("active"),true);activeClub(clubId,true);access.staff(clubId,actor);
        db.one("SELECT id FROM recurrence_rules WHERE id=? AND club_id=? FOR UPDATE",ruleId,clubId);db.update("UPDATE recurrence_rules SET active=? WHERE id=?",active,ruleId);
        if(active)generateRule(ruleId);activity.audit(clubId,actor,"RECURRENCE_TOGGLE",Long.toString(ruleId),active?"자동 생성 재개 (기존 일정 유지)":"자동 생성 중지 (기존 일정 유지)");
    }
    /** Clock-injected and idempotent; safe to invoke repeatedly from scheduler or tests. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int generateRecurrences() {
        int created=0;for(var row:db.all("SELECT r.id FROM recurrence_rules r JOIN clubs c ON c.id=r.club_id WHERE r.active=TRUE AND c.status='ACTIVE' ORDER BY r.club_id,r.id"))created+=generateRule(id(row,"id"));return created;
    }
    private int generateRule(long ruleId) {
        long clubId=id(db.one("SELECT club_id FROM recurrence_rules WHERE id=?",ruleId),"club_id");
        Map<String,Object> club=access.lockClub(clubId);
        Map<String,Object> rule=db.one("SELECT * FROM recurrence_rules WHERE id=? FOR UPDATE",ruleId);
        if(!Boolean.parseBoolean(Objects.toString(rule.get("active"),"false")) && !(rule.get("active") instanceof Number n && n.intValue()==1))return 0;
        if(!"ACTIVE".equals(str(club,"status")))return 0;
        if(money(rule.get("fee"),"참가비").add(money(rule.get("lesson_fee"),"레슨비")).signum()>0 && (str(club,"bank_name").isBlank() || str(club,"bank_account").isBlank() || str(club,"bank_holder").isBlank()))return 0;
        int day=((Number)rule.get("day_of_week")).intValue(),weeks=((Number)rule.get("weeks_ahead")).intValue();
        LocalTime startTime=LocalTime.parse(rule.get("start_time").toString());LocalDate first=now().toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.of(day)));
        if(!LocalDateTime.of(first,startTime).isAfter(now()))first=first.plusWeeks(1);
        int created=0;for(int i=0;i<weeks;i++){
            LocalDateTime start=LocalDateTime.of(first.plusWeeks(i),startTime);
            if(db.maybe("SELECT id FROM events WHERE recurrence_id=? AND starts_at=?",ruleId,start)!=null)continue;
            Map<String,Object> e=new HashMap<>(rule);e.put("starts_at",start);e.put("ends_at",start.plusMinutes(((Number)rule.get("duration_minutes")).longValue()));e.put("cancel_until",start.minusHours(((Number)rule.get("cancel_hours")).longValue()));e.put("promotion_until",start.minusHours(((Number)rule.get("promotion_hours")).longValue()));e.put("payment_due",start);
            insertEvent(id(rule,"club_id"),ruleId,e,club);created++;
        }return created;
    }
    /** Sends at most one reminder per 24h and never treats a transfer claim as unpaid. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public int sendPaymentReminders() {
        int count=0;LocalDateTime current=now();
        for(var candidate:db.all("SELECT DISTINCT e.id,e.club_id FROM events e JOIN clubs c ON c.id=e.club_id JOIN registrations r ON r.event_id=e.id WHERE e.status='OPEN' AND c.status='ACTIVE' AND e.starts_at>? AND r.status='CONFIRMED' AND r.payment_status IN ('UNPAID','RECHECK') AND r.amount>0 AND r.due_at<=? AND (r.reminded_at IS NULL OR r.reminded_at<=?) ORDER BY e.club_id,e.id",current,current.plusHours(24),current.minusHours(24))){
            Map<String,Object> e=event(id(candidate,"id"),true);if(!"OPEN".equals(str(e,"status")) || !"ACTIVE".equals(str(db.one("SELECT status FROM clubs WHERE id=?",id(e,"club_id")),"status")))continue;
            for(var row:db.all("SELECT * FROM registrations WHERE event_id=? AND status='CONFIRMED' AND payment_status IN ('UNPAID','RECHECK') AND amount>0 AND due_at<=? AND (reminded_at IS NULL OR reminded_at<=?)",id(e,"id"),current.plusHours(24),current.minusHours(24))){
                LocalDateTime due=time(row,"due_at");String title=due.isBefore(current)?"입금 기한이 지났습니다":"운동 참가비 입금 안내";
                activity.notify(id(row,"user_id"),"PAYMENT_REMINDER",title,str(e,"title")+" · 입금 기한 "+due.toString().replace('T',' ')+" · 이체 후 ‘이체했어요’를 눌러 주세요.",link(id(e,"id")));
                db.update("UPDATE registrations SET reminded_at=? WHERE id=?",current,id(row,"id"));count++;
            }
        }return count;
    }
    public Map<String,Object> finance(long clubId,String month,String basis) {
        access.staff(clubId,access.current());require(Set.of("payment","event").contains(basis),"조회 기준은 payment 또는 event여야 합니다.");
        YearMonth ym;try{ym=YearMonth.parse(month);}catch(RuntimeException e){throw bad("월은 YYYY-MM 형식이어야 합니다.");}
        LocalDateTime start=ym.atDay(1).atStartOfDay(),end=ym.plusMonths(1).atDay(1).atStartOfDay();
        boolean byPayment="payment".equals(basis);
        String filter=byPayment?"((r.paid_at>=? AND r.paid_at<?) OR (r.refunded_at>=? AND r.refunded_at<?) OR (e.starts_at>=? AND e.starts_at<?))":"e.starts_at>=? AND e.starts_at<?";
        List<Object> args=new ArrayList<>();args.add(clubId);args.add(start);args.add(end);if(byPayment){args.add(start);args.add(end);args.add(start);args.add(end);}
        List<Map<String,Object>> rows=db.all("SELECT r.*,u.name,u.name user_name,e.title event_title,e.starts_at,e.status event_status FROM registrations r JOIN events e ON e.id=r.event_id JOIN app_users u ON u.id=r.user_id WHERE e.club_id=? AND "+filter+" ORDER BY e.starts_at,r.id",args.toArray());
        BigDecimal expected=BigDecimal.ZERO,confirmed=BigDecimal.ZERO,unpaid=BigDecimal.ZERO,refundDue=BigDecimal.ZERO,refunded=BigDecimal.ZERO;
        for(var row:rows){
            BigDecimal amount=money(row.get("amount"),"금액");String payment=str(row,"payment_status");
            boolean eventInPeriod=inPeriod(time(row,"starts_at"),start,end),paidInPeriod=inPeriod(time(row,"paid_at"),start,end),refundedInPeriod=inPeriod(time(row,"refunded_at"),start,end);
            boolean expectedInPeriod=!byPayment || eventInPeriod;
            if(expectedInPeriod && "CONFIRMED".equals(str(row,"status"))){
                expected=expected.add(amount);
                if(Set.of("UNPAID","REQUESTED","RECHECK").contains(payment))unpaid=unpaid.add(amount);
            }
            BigDecimal receivedAmount=time(row,"paid_at")!=null && (!byPayment || paidInPeriod)?amount:BigDecimal.ZERO;
            BigDecimal refundedAmount="REFUNDED".equals(payment) && (!byPayment || refundedInPeriod)?amount:BigDecimal.ZERO;
            confirmed=confirmed.add(receivedAmount);refunded=refunded.add(refundedAmount);
            if("REFUND_DUE".equals(payment) && (!byPayment || paidInPeriod))refundDue=refundDue.add(amount);
            row.put("period_received",receivedAmount);row.put("period_refunded",refundedAmount);
        }
        String note=byPayment?"입금액은 실제 입금 확인월, 환불액은 실제 환불 완료월 기준입니다. 청구 예정액·미확인액은 운동 개최월 기준이며, 환불 대기액은 해당월 입금 중 현재 미환불 금액입니다. 입금액에서 환불액을 차감하면 해당월 순입금액입니다.":"운동 개최월 기준입니다. 입금 확인액은 해당 운동의 전체 수입, 환불액은 해당 운동의 전체 환불 완료액입니다.";
        return Map.of("summary",Map.of("expected",expected,"confirmed",confirmed,"unpaid",unpaid,"refund_due",refundDue,"refunded",refunded),"rows",rows,"month",month,"basis",basis,"basis_note",note);
    }
    private boolean inPeriod(LocalDateTime value,LocalDateTime start,LocalDateTime end){return value!=null && !value.isBefore(start) && value.isBefore(end);}
}
