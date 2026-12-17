package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;
import kr.clubmate.dto.*;

import org.springframework.stereotype.Service;
import org.springframework.core.env.Environment;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
/** 클럽 만들기 · 가입 · 탈퇴 · 회원 관리 · 설정 · 관리자 양도. 컨트롤러는 이 클래스를 호출만 합니다. */
@Service
public class ClubService {
    private final Db db; private final Access access; private final Activity activity; private final Clock clock; private final Environment env; private final EventService events;
    public ClubService(Db db,Access access,Activity activity,Clock clock,Environment env,EventService events) {
        this.db=db;this.access=access;this.activity=activity;this.clock=clock;this.env=env;this.events=events;
    }
    
    public Map<String,Object> bootstrap() {
        Actor a=access.optional();var result=new LinkedHashMap<String,Object>();
        result.put("me",a==null?null:db.one("SELECT id,name,email,region,bio,platform_admin FROM app_users WHERE id=?",a.id()));
        result.put("myClubs",a==null?List.of():db.all("SELECT c.id,c.name,c.sport,c.region,c.status,m.role,m.status AS membership_status FROM clubs c JOIN memberships m ON m.club_id=c.id WHERE m.user_id=? AND m.status IN ('ACTIVE','PENDING') ORDER BY c.name",a.id()));
        result.put("config",Map.of("kakaoMapKey",env.getProperty("clubmate.kakao-map-key",""),"kakaoLogin",!env.getProperty("clubmate.kakao-client-id","").isBlank(),"naverLogin",!env.getProperty("clubmate.naver-client-id","").isBlank()&&!env.getProperty("clubmate.naver-client-secret","").isBlank(),"googleLogin",!env.getProperty("clubmate.google-client-id","").isBlank()&&!env.getProperty("clubmate.google-client-secret","").isBlank(),"demo",env.getProperty("clubmate.demo",Boolean.class,false)));
        result.put("stats",Map.of("clubs",Db.id(db.one("SELECT COUNT(*) AS n FROM clubs WHERE status='ACTIVE' AND visibility='PUBLIC'"),"n"),"members",Db.id(db.one("SELECT COUNT(*) AS n FROM app_users WHERE enabled=TRUE"),"n"),"events",Db.id(db.one("SELECT COUNT(*) AS n FROM events e JOIN clubs c ON c.id=e.club_id WHERE e.status='OPEN' AND c.status='ACTIVE' AND c.visibility='PUBLIC' AND e.starts_at>?",LocalDateTime.now(clock)),"n")));
        return result;
    }
    
    public List<Map<String,Object>> clubs(String search,String sport,String region) {
        Actor a=access.optional();String find="%"+search.trim()+"%";
        return db.all("SELECT c.id,c.name,c.sport,c.region,c.description,c.venue,c.address,c.latitude,c.longitude,c.visibility,c.join_policy,c.status,c.created_at,(SELECT COUNT(*) FROM memberships m WHERE m.club_id=c.id AND m.status='ACTIVE') AS member_count,(SELECT COUNT(*) FROM memberships m JOIN app_users u ON u.id=m.user_id WHERE m.club_id=c.id AND m.status='ACTIVE' AND u.gender='MALE') AS male_count,(SELECT COUNT(*) FROM memberships m JOIN app_users u ON u.id=m.user_id WHERE m.club_id=c.id AND m.status='ACTIVE' AND u.gender='FEMALE') AS female_count,(SELECT MIN(e.starts_at) FROM events e WHERE e.club_id=c.id AND e.status='OPEN' AND e.starts_at>?) AS next_event FROM clubs c WHERE c.status='ACTIVE' AND (c.visibility='PUBLIC' OR EXISTS(SELECT 1 FROM memberships m WHERE m.club_id=c.id AND m.user_id=? AND m.status='ACTIVE')) AND (c.name LIKE ? OR c.description LIKE ?) AND (?='' OR c.sport=?) AND (?='' OR c.region LIKE ?) ORDER BY c.created_at DESC",LocalDateTime.now(clock),a==null?0:a.id(),find,find,sport,sport,region,"%"+region+"%");
    }
    
    public Map<String,Object> club(long id) {
        var c=db.one("SELECT * FROM clubs WHERE id=?",id);Actor a=access.optional();
        var m=a==null?null:db.maybe("SELECT * FROM memberships WHERE club_id=? AND user_id=?",id,a.id());
        boolean member=m!=null&&"ACTIVE".equals(m.get("status"))&&"ACTIVE".equals(c.get("status"));
        boolean staff=member&&!"MEMBER".equals(m.get("role")),owner=member&&"OWNER".equals(m.get("role"));
        if(!member) { c.remove("bank_name");c.remove("bank_account");c.remove("bank_holder"); }
        if(!member&&(!"ACTIVE".equals(c.get("status"))||"PRIVATE".equals(c.get("visibility"))))
            c.keySet().removeIf(k->!Set.of("id","name","sport","region","visibility","join_policy","status","board_policy").contains(k));
        var r=new LinkedHashMap<String,Object>();r.put("club",c);r.put("membership",m);r.put("staff",staff);r.put("owner",owner);
        long activeMembers=Db.id(db.one("SELECT COUNT(*) AS n FROM memberships WHERE club_id=? AND status='ACTIVE'",id),"n");
        r.put("can_delete",owner&&activeMembers==1);
        r.put("stats",Map.of("members",activeMembers,"events",Db.id(db.one("SELECT COUNT(*) AS n FROM events WHERE club_id=? AND status<>'CANCELLED'",id),"n")));
        // 가입 전에도 볼 수 있는 멤버 구성: 개인 성별은 내보내지 않고 인원 합계만 보냅니다.
        r.put("composition",composition(id));
        String memberColumns=staff?"m.*":"m.id,m.club_id,m.user_id,m.role,m.status,m.skill_grade,m.joined_at";
        r.put("members",member?db.all("SELECT "+memberColumns+",u.name AS user_name,p.primary_position,p.secondary_position,p.grade AS self_grade FROM memberships m JOIN app_users u ON u.id=m.user_id LEFT JOIN sport_profiles p ON p.user_id=u.id AND p.sport=? WHERE m.club_id=? "+(staff?"":"AND m.status='ACTIVE' ")+"ORDER BY CASE m.role WHEN 'OWNER' THEN 0 WHEN 'STAFF' THEN 1 ELSE 2 END,m.joined_at",c.get("sport"),id):List.of());
        r.put("events",member?db.all("SELECT e.id,e.club_id,e.title,e.sport,e.location,e.starts_at,e.ends_at,e.capacity,e.fee,e.status,e.courts,(SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='CONFIRMED') AS confirmed_count,(SELECT COUNT(*) FROM registrations r WHERE r.event_id=e.id AND r.status='WAITLIST') AS waitlist_count FROM events e WHERE club_id=? ORDER BY starts_at DESC LIMIT 100",id):List.of());
        r.put("posts",member?db.all("SELECT p.id,p.club_id,p.user_id,p.type,p.title,p.body,p.created_at,u.name AS user_name,(SELECT COUNT(*) FROM comments x WHERE x.post_id=p.id AND x.deleted=FALSE) AS comment_count,(SELECT COUNT(*) FROM post_attachments f WHERE f.post_id=p.id) AS attachment_count FROM posts p JOIN app_users u ON u.id=p.user_id WHERE p.club_id=? AND p.deleted=FALSE ORDER BY CASE p.type WHEN 'NOTICE' THEN 0 ELSE 1 END,p.created_at DESC LIMIT 100",id):List.of());
        return r;
    }
    public Map<String,Object> composition(long clubId) {
        var g=db.one("SELECT COUNT(*) AS total,COALESCE(SUM(CASE WHEN u.gender='MALE' THEN 1 ELSE 0 END),0) AS male,COALESCE(SUM(CASE WHEN u.gender='FEMALE' THEN 1 ELSE 0 END),0) AS female FROM memberships m JOIN app_users u ON u.id=m.user_id WHERE m.club_id=? AND m.status='ACTIVE'",clubId);
        long total=Db.id(g,"total"),male=Db.id(g,"male"),female=Db.id(g,"female");
        return Map.of("members",total,"male",male,"female",female,"unknown",total-male-female);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> boardPolicy(long id,Map<String,Object> b) {
        Actor a=access.current();access.lockClub(id);access.staff(id,a);
        String policy=Input.choice(b,"board_policy","","STAFF","MEMBERS");
        db.update("UPDATE clubs SET board_policy=? WHERE id=?",policy,id);
        activity.audit(id,a,"BOARD_POLICY","club:"+id,"STAFF".equals(policy)?"게시판 글쓰기: 운영진만":"게시판 글쓰기: 모든 멤버");
        return Map.of("board_policy",policy);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> create(ClubRequest body) {
        // 글자 수 · 허용값 같은 형식 검사는 컨트롤러의 @Valid 가 이미 끝냈습니다. 여기서는 업무 규칙(클럽명 중복)만 확인합니다.
        Actor a=access.current();String name=Names.club(body.name()),sport=Input.or(body.sport(),"BADMINTON"),region=Input.clean(body.region());
        Names.lock(db);a=access.current();Names.requireAvailable(db,"club",name,null);
        String visibility=Input.or(body.visibility(),"PUBLIC"),policy=Input.or(body.joinPolicy(),"APPROVAL");
        long id=db.insert("INSERT INTO clubs(name,sport,region,description,venue,address,latitude,longitude,visibility,join_policy,bank_name,bank_account,bank_holder,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",name,sport,region,Input.clean(body.description()),Input.clean(body.venue()),Input.clean(body.address()),body.latitude(),body.longitude(),visibility,policy,Input.clean(body.bankName()),Input.clean(body.bankAccount()),Input.clean(body.bankHolder()),LocalDateTime.now(clock));
        db.insert("INSERT INTO memberships(club_id,user_id,role,status,joined_at) VALUES(?,?,'OWNER','ACTIVE',?)",id,a.id(),LocalDateTime.now(clock));
        period(id,a.id(),"OWNER");
        activity.audit(id,a,"CLUB_CREATED","club:"+id,name);return Map.of("id",id);
    }
    private Double coordinate(Map<String,Object> b,String k,double min,double max) {
        if(b.get(k)==null||b.get(k).toString().isBlank()) return null;
        double d=Double.parseDouble(b.get(k).toString());Access.require(Double.isFinite(d)&&d>=min&&d<=max,"위도·경도 범위를 확인해 주세요.");return d;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> join(long id,Map<String,Object> body) {
        Actor a=access.current();var c=db.one("SELECT * FROM clubs WHERE id=? FOR UPDATE",id);
        Access.require("ACTIVE".equals(c.get("status")),"활동 중인 클럽만 가입할 수 있습니다.");
        var m=db.maybe("SELECT * FROM memberships WHERE club_id=? AND user_id=?",id,a.id());
        Access.forbidden(m==null||!"EXPELLED".equals(m.get("status")),"재가입이 제한된 클럽입니다.");
        if(m!=null&&Set.of("ACTIVE","PENDING").contains(Db.str(m,"status"))) return Map.of("status",m.get("status"));
        String status="OPEN".equals(c.get("join_policy"))?"ACTIVE":"PENDING",message=Input.text(body,"message",0,500);
        if(m==null) db.insert("INSERT INTO memberships(club_id,user_id,status,message,joined_at) VALUES(?,?,?,?,?)",id,a.id(),status,message,LocalDateTime.now(clock));
        else db.update("UPDATE memberships SET status=?,role='MEMBER',message=?,joined_at=?,left_at=NULL WHERE id=?",status,message,LocalDateTime.now(clock),m.get("id"));
        if("ACTIVE".equals(status)) period(id,a.id(),"MEMBER");
        activity.staff(id,"JOIN_REQUEST","클럽 가입 소식",a.name()+" 님이 "+("ACTIVE".equals(status)?"가입했습니다.":"가입을 신청했습니다."),"#/clubs/"+id);
        activity.notify(a.id(),"JOIN_RESULT","클럽 가입 안내",c.get("name")+": "+("ACTIVE".equals(status)?"가입되었습니다.":"승인 대기 중입니다."),"#/clubs/"+id);
        activity.audit(id,a,"MEMBERSHIP_JOIN","user:"+a.id(),status);return Map.of("status",status);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> leave(long id) {
        Actor a=access.current();db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);
        var m=db.one("SELECT * FROM memberships WHERE club_id=? AND user_id=?",id,a.id());
        Access.require(Set.of("ACTIVE","PENDING").contains(Db.str(m,"status")),"이미 탈퇴하거나 처리된 가입 상태입니다.");
        if("OWNER".equals(m.get("role"))){
            long active=Db.id(db.one("SELECT COUNT(*) n FROM memberships WHERE club_id=? AND status='ACTIVE'",id),"n");
            Access.require(false,active==1?"관리자 혼자 남은 클럽입니다. 클럽 설정의 '클럽 탈퇴 (클럽 삭제)'로 탈퇴하면 클럽이 함께 삭제됩니다.":"관리자 양도를 완료한 후 탈퇴해 주세요.");
        }
        removeAttendance(id,a.id());
        db.update("UPDATE memberships SET status='LEFT',role='MEMBER',left_at=? WHERE id=?",LocalDateTime.now(clock),m.get("id"));
        endPeriod(id,a.id(),Db.str(m,"role"),"LEFT");
        activity.audit(id,a,"MEMBERSHIP_LEFT","user:"+a.id(),"클럽 탈퇴 및 향후 참석 취소");return Map.of("ok",true);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> deleteClub(long id,Map<String,Object> body) {
        Actor actor=access.current();var club=access.lockClub(id);
        var membership=db.maybe("SELECT * FROM memberships WHERE club_id=? AND user_id=?",id,actor.id());
        if("CLOSED".equals(club.get("status"))){
            Access.forbidden(membership!=null&&"OWNER".equals(membership.get("role")),"이 클럽의 관리자만 삭제 상태를 확인할 수 있습니다.");
            Access.require(Names.normalizeName(body.get("confirm_name")).equals(Db.str(club,"name")),"현재 클럽명을 확인한 뒤 다시 시도해 주세요.");
            return Map.of("ok",true,"status","CLOSED","cancelled_events",0,"pending_rejected",0,"already_closed",true);
        }
        access.owner(id,actor);
        Access.require(Names.normalizeName(body.get("confirm_name")).equals(Db.str(club,"name")),"현재 클럽명을 확인한 뒤 다시 시도해 주세요.");
        String reason=Input.text(body,"reason",0,500);
        long active=Db.id(db.one("SELECT COUNT(*) n FROM memberships WHERE club_id=? AND status='ACTIVE'",id),"n");
        Access.require(active==1,"다른 활동 회원이 있는 클럽은 관리자를 양도한 후 탈퇴해 주세요.");
        long unsettled=Db.id(db.one("SELECT COUNT(*) n FROM registrations r JOIN events e ON e.id=r.event_id WHERE e.club_id=? AND (r.payment_status IN ('REQUESTED','REFUND_DUE','RECHECK') OR (e.status='OPEN' AND e.ends_at>? AND r.payment_status='CONFIRMED' AND r.amount>0))",id,LocalDateTime.now(clock)),"n");
        Access.require(unsettled==0,"미확인 입금·환불 내역을 먼저 정리한 뒤 클럽을 삭제해 주세요.");
        int cancelled=events.cancelUpcomingForClosure(id,actor);
        db.update("UPDATE recurrence_rules SET active=FALSE WHERE club_id=? AND active=TRUE",id);
        List<Map<String,Object>> pending=db.all("SELECT user_id FROM memberships WHERE club_id=? AND status='PENDING' ORDER BY id",id);
        int rejected=db.update("UPDATE memberships SET status='REJECTED',left_at=? WHERE club_id=? AND status='PENDING'",LocalDateTime.now(clock),id);
        db.update("UPDATE transfer_requests SET status='REJECTED' WHERE club_id=? AND status='PENDING'",id);
        db.update("UPDATE memberships SET status='LEFT',left_at=? WHERE club_id=? AND user_id=?",LocalDateTime.now(clock),id,actor.id());
        endPeriod(id,actor.id(),"OWNER","CLOSED");
        db.update("UPDATE clubs SET status='CLOSED' WHERE id=?",id);
        for(var request:pending)activity.notify(Db.id(request,"user_id"),"JOIN_RESULT","클럽 가입 신청이 종료되었습니다",Db.str(club,"name")+" 클럽이 폐쇄되어 가입 신청이 종료되었습니다.","#/profile");
        activity.notify(actor.id(),"CLUB_CLOSED","클럽이 삭제 처리되었습니다",Db.str(club,"name")+" · 기존 운동·입금·활동 기록은 보존됩니다.","#/profile");
        activity.audit(id,actor,"CLUB_CLOSED","club:"+id,"단독 관리자 폐쇄 / 운동 취소 "+cancelled+"개 / 가입 신청 정리 "+rejected+"명 / "+reason);
        return Map.of("ok",true,"status","CLOSED","cancelled_events",cancelled,"pending_rejected",rejected,"already_closed",false);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> memberAction(long id,long userId,Map<String,Object> body) {
        Actor a=access.current();db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);access.staff(id,a);
        var m=db.one("SELECT * FROM memberships WHERE club_id=? AND user_id=?",id,userId);
        String action=Input.choice(body,"action","","APPROVE","REJECT","PROMOTE","DEMOTE","EXPEL","UNBAN"),reason=Input.text(body,"reason",0,1000);
        switch(action) {
            case "APPROVE","REJECT" -> {
                Access.require("PENDING".equals(m.get("status")),"가입 승인 대기 상태가 아닙니다.");
                db.update("UPDATE memberships SET status=?,joined_at=? WHERE id=?",action.equals("APPROVE")?"ACTIVE":"REJECTED",LocalDateTime.now(clock),m.get("id"));
                if(action.equals("APPROVE")) period(id,userId,Db.str(m,"role"));
            }
            case "PROMOTE","DEMOTE" -> {
                access.owner(id,a);Access.require("ACTIVE".equals(m.get("status"))&&!"OWNER".equals(m.get("role")),"활동 중인 일반회원 또는 부운영진만 변경할 수 있습니다.");
                if((action.equals("PROMOTE")&&"STAFF".equals(m.get("role")))||(action.equals("DEMOTE")&&"MEMBER".equals(m.get("role")))) return Map.of("ok",true);
                db.update("UPDATE memberships SET role=? WHERE id=?",action.equals("PROMOTE")?"STAFF":"MEMBER",m.get("id"));
            }
            case "EXPEL" -> {
                Access.require("MEMBER".equals(m.get("role"))&&"ACTIVE".equals(m.get("status")),"일반회원만 방출할 수 있습니다. 운영진은 먼저 권한을 해제해 주세요.");
                Access.require(!reason.isBlank(),"방출 사유를 입력해 주세요.");removeAttendance(id,userId);
                db.update("UPDATE memberships SET status='EXPELLED',left_at=? WHERE id=?",LocalDateTime.now(clock),m.get("id"));
                endPeriod(id,userId,Db.str(m,"role"),"EXPELLED");
            }
            case "UNBAN" -> {
                Access.require("EXPELLED".equals(m.get("status")),"재가입 제한 중인 회원이 아닙니다.");
                db.update("UPDATE memberships SET status='LEFT' WHERE id=?",m.get("id"));
            }
        }
        activity.audit(id,a,"MEMBER_"+action,"user:"+userId,"이전 상태="+m.get("status")+", 이전 권한="+m.get("role")+"; "+reason);
        activity.notify(userId,"MEMBERSHIP","클럽 회원 상태 변경",db.one("SELECT name FROM clubs WHERE id=?",id).get("name")+": "+action+(reason.isBlank()?"":" / "+reason),"#/clubs/"+id);
        return Map.of("ok",true);
    }
    private void removeAttendance(long clubId,long userId) {
        for(var e:db.all("SELECT e.id FROM events e JOIN registrations r ON r.event_id=e.id WHERE e.club_id=? AND e.ends_at>? AND e.status='OPEN' AND r.user_id=? AND r.status<>'CANCELLED' ORDER BY e.id",clubId,LocalDateTime.now(clock),userId)) {
            long eventId=Db.id(e,"id");db.one("SELECT id FROM events WHERE id=? FOR UPDATE",eventId);
            db.update("UPDATE registrations SET status='CANCELLED',payment_status=CASE WHEN payment_status='CONFIRMED' THEN 'REFUND_DUE' ELSE payment_status END WHERE event_id=? AND user_id=?",eventId,userId);
            db.update("DELETE FROM assignments WHERE event_id=? AND user_id=?",eventId,userId);
            events.promote(eventId);
        }
    }
    private void period(long clubId,long userId,String role) {
        db.insert("INSERT INTO membership_periods(club_id,user_id,role,joined_at) VALUES(?,?,?,?)",clubId,userId,role,LocalDateTime.now(clock));
    }
    private void endPeriod(long clubId,long userId,String role,String reason) {
        db.update("UPDATE membership_periods SET role=?,left_at=?,end_reason=? WHERE club_id=? AND user_id=? AND left_at IS NULL",role,LocalDateTime.now(clock),reason,clubId,userId);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> settings(long id,Map<String,Object> b) {
        Actor a=access.current();db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);access.owner(id,a);
        var before=db.one("SELECT * FROM clubs WHERE id=?",id);
        String name=Names.club(b.get("name"));Names.lock(db);Names.requireAvailable(db,"club",name,id);
        String address=b.containsKey("address")?Input.text(b,"address",1,200):Db.str(before,"address");
        boolean addressChanged=!address.equals(Db.str(before,"address"));
        Double lat=b.containsKey("latitude")?coordinate(b,"latitude",-90,90):addressChanged?null:coordinate(before,"latitude",-90,90);
        Double lng=b.containsKey("longitude")?coordinate(b,"longitude",-180,180):addressChanged?null:coordinate(before,"longitude",-180,180);
        db.update("UPDATE clubs SET name=?,description=?,venue=?,address=?,latitude=?,longitude=?,visibility=?,join_policy=?,bank_name=?,bank_account=?,bank_holder=? WHERE id=?",name,Input.text(b,"description",0,3000),Input.text(b,"venue",0,200),address,lat,lng,Input.choice(b,"visibility","PUBLIC","PUBLIC","PRIVATE"),Input.choice(b,"join_policy","APPROVAL","OPEN","APPROVAL"),Input.text(b,"bank_name",0,40),Input.text(b,"bank_account",0,100),Input.text(b,"bank_holder",0,60),id);
        activity.audit(id,a,"CLUB_SETTINGS","club:"+id,"클럽 정보 변경; 이전 은행="+before.get("bank_name")+", 이전 예금주="+before.get("bank_holder"));
        activity.staff(id,"CLUB_SETTINGS","클럽 운영 정보 변경",a.name()+" 님이 클럽 정보 또는 계좌를 변경했습니다. 기존 운동에 안내된 계좌는 해당 운동의 기록으로 유지됩니다.","#/clubs/"+id);
        return Map.of("ok",true);
    }
    
    public List<Map<String,Object>> transfers(long id) {
        Actor a=access.current();access.member(id,a);
        return db.all("SELECT t.*,u.name AS user_name,u.name AS to_name,f.name AS from_name FROM transfer_requests t JOIN app_users u ON u.id=t.to_user_id JOIN app_users f ON f.id=t.from_user_id WHERE t.club_id=? AND t.status='PENDING' AND (t.from_user_id=? OR t.to_user_id=?) ORDER BY t.id DESC",id,a.id(),a.id());
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> transfer(long id,Map<String,Object> b) {
        Actor a=access.current();db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);access.owner(id,a);long target=Input.number(b,"userId");
        Access.require(target!=a.id(),"다른 회원을 선택해 주세요.");access.member(id,new Actor(target,"",false));
        db.update("UPDATE transfer_requests SET status='REJECTED' WHERE club_id=? AND status='PENDING'",id);
        long request=db.insert("INSERT INTO transfer_requests(club_id,from_user_id,to_user_id,created_at) VALUES(?,?,?,?)",id,a.id(),target,LocalDateTime.now(clock));
        activity.notify(target,"TRANSFER","클럽 관리자 양도 요청",a.name()+" 님이 관리자 권한 양도를 요청했습니다. 수락하면 관리자가 됩니다.","#/clubs/"+id);
        activity.audit(id,a,"TRANSFER_REQUEST","user:"+target,"request:"+request);return Map.of("id",request);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> acceptTransfer(long id,long requestId,Map<String,Object> b) {
        Actor a=access.current();db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);access.member(id,a);
        var t=db.one("SELECT * FROM transfer_requests WHERE id=? AND club_id=?",requestId,id);
        Access.forbidden(Db.id(t,"to_user_id")==a.id(),"양도받을 회원만 응답할 수 있습니다.");Access.require("PENDING".equals(t.get("status")),"이미 처리된 양도 요청입니다.");
        boolean accept=Boolean.TRUE.equals(b.get("accept"));long previous=Db.id(t,"from_user_id");
        if(accept) {
            access.owner(id,new Actor(previous,"",false));
            db.update("UPDATE memberships SET role='MEMBER' WHERE club_id=? AND user_id=?",id,previous);
            db.update("UPDATE memberships SET role='OWNER' WHERE club_id=? AND user_id=?",id,a.id());
        }
        db.update("UPDATE transfer_requests SET status=? WHERE id=?",accept?"ACCEPTED":"REJECTED",requestId);
        activity.audit(id,a,accept?"TRANSFER_ACCEPTED":"TRANSFER_REJECTED","request:"+requestId,"from="+previous+", to="+a.id());
        activity.notify(previous,"TRANSFER","관리자 양도 결과",a.name()+" 님이 양도 요청을 "+(accept?"수락":"거절")+"했습니다.","#/clubs/"+id);
        return Map.of("ok",true);
    }
    public List<Map<String,Object>> audit(long id) {
        access.staff(id,access.current());return db.all("SELECT a.*,u.name AS user_name FROM audit_logs a JOIN app_users u ON u.id=a.actor_id WHERE a.club_id=? ORDER BY a.id DESC LIMIT 300",id);
    }
}
