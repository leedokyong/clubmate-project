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
/** 신고 접수와 전체 관리자 화면 · 제재. */
@Service
public class AdminService {
    private final Db db; private final Access access; private final Activity activity; private final Clock clock; private final BoardService board;
    public AdminService(Db db,Access access,Activity activity,Clock clock,BoardService board) { this.db=db;this.access=access;this.activity=activity;this.clock=clock;this.board=board; }
    public Map<String,Object> report(ReportRequest b) {
        Actor a=access.current();String type=b.targetType();long target=b.targetId();String reason=b.reason().trim();Access.require(reason.length()>=5,"신고 사유는 5~1000자로 입력해 주세요.");
        switch(type) {
            case "POST" -> access.member(Db.id(db.one("SELECT club_id FROM posts WHERE id=? AND deleted=FALSE",target),"club_id"),a);
            case "COMMENT" -> access.member(Db.id(db.one("SELECT p.club_id FROM comments c JOIN posts p ON p.id=c.post_id WHERE c.id=? AND c.deleted=FALSE",target),"club_id"),a);
            case "CLUB" -> db.one("SELECT id FROM clubs WHERE id=?",target);
            case "USER" -> db.one("SELECT id FROM app_users WHERE id=?",target);
        }
        long id=db.insert("INSERT INTO reports(reporter_id,target_type,target_id,reason,created_at) VALUES(?,?,?,?,?)",a.id(),type,target,reason,LocalDateTime.now(clock));
        for(var admin:db.all("SELECT id FROM app_users WHERE platform_admin=TRUE AND enabled=TRUE")) activity.notify(Db.id(admin,"id"),"REPORT","새 신고 접수",type+" 신고가 접수되었습니다.","#/admin");
        return Map.of("id",id);
    }
    public Map<String,Object> admin() {
        Access.forbidden(access.current().platformAdmin(),"전체 관리자만 이용할 수 있습니다.");
        return Map.of("reports",db.all("SELECT r.*,u.name AS user_name FROM reports r JOIN app_users u ON u.id=r.reporter_id ORDER BY r.id DESC LIMIT 300"),"clubs",db.all("SELECT id,name,sport,region,status,visibility FROM clubs ORDER BY id DESC"),"users",db.all("SELECT id,name,email,enabled,platform_admin,created_at FROM app_users ORDER BY id DESC"),"posts",db.all("SELECT p.*,c.name AS club_name,u.name AS user_name FROM posts p JOIN clubs c ON c.id=p.club_id JOIN app_users u ON u.id=p.user_id ORDER BY p.id DESC LIMIT 1000"),"audit",db.all("SELECT a.*,u.name AS user_name FROM audit_logs a JOIN app_users u ON u.id=a.actor_id ORDER BY a.id DESC LIMIT 300"));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> adminAction(Map<String,Object> b) {
        Actor a=access.current();Access.forbidden(a.platformAdmin(),"전체 관리자만 이용할 수 있습니다.");
        String type=Input.choice(b,"type","","POST","COMMENT","CLUB","USER","REPORT"),action=Input.choice(b,"action","","DELETE","SUSPEND","RESTORE","RESOLVE"),reason=Input.text(b,"reason",3,1000);long id=Input.number(b,"id"),club=0;
        switch(type) {
            case "POST" -> { Access.require(action.equals("DELETE"),"게시글 삭제 작업을 선택해 주세요.");var p=board.lockedPost(id);club=Db.id(p,"club_id");db.update("UPDATE posts SET deleted=TRUE WHERE id=?",id); }
            case "COMMENT" -> {
                Access.require(action.equals("DELETE"),"댓글 삭제 작업을 선택해 주세요.");
                var location=db.one("SELECT p.club_id FROM comments c JOIN posts p ON p.id=c.post_id WHERE c.id=?",id);
                club=Db.id(location,"club_id");access.lockClub(club);
                db.one("SELECT id FROM comments WHERE id=? AND deleted=FALSE FOR UPDATE",id);db.update("UPDATE comments SET deleted=TRUE WHERE id=?",id);
            }
            case "CLUB" -> {
                Access.require(Set.of("SUSPEND","RESTORE","DELETE").contains(action),"클럽 제재 작업을 선택해 주세요.");db.one("SELECT id FROM clubs WHERE id=? FOR UPDATE",id);club=id;
                String next=action.equals("RESTORE")?"ACTIVE":action.equals("DELETE")?"CLOSED":"SUSPENDED";
                if(action.equals("RESTORE"))Access.require(Db.id(db.one("SELECT COUNT(*) n FROM memberships WHERE club_id=? AND role='OWNER' AND status='ACTIVE'",id),"n")>0,"활동 중인 클럽 관리자가 없는 폐쇄 클럽은 복원할 수 없습니다.");
                if(next.equals(db.one("SELECT status FROM clubs WHERE id=?",id).get("status"))) return Map.of("ok",true);
                db.update("UPDATE clubs SET status=? WHERE id=?",next,id);
                for(var m:db.all("SELECT user_id FROM memberships WHERE club_id=? AND status='ACTIVE'",id)) activity.notify(Db.id(m,"user_id"),"MODERATION","클럽 운영 상태 변경",reason,"#/clubs/"+id);
            }
            case "USER" -> {
                Access.require(Set.of("SUSPEND","RESTORE").contains(action),"회원 정지 또는 해제를 선택해 주세요.");
                for(var c:db.all("SELECT club_id FROM memberships WHERE user_id=? AND status='ACTIVE' ORDER BY club_id",id)) access.lockClub(Db.id(c,"club_id"));
                var u=db.one("SELECT * FROM app_users WHERE id=? FOR UPDATE",id);Access.require(!Db.flag(u,"platform_admin"),"전체 관리자 계정은 이 화면에서 정지할 수 없습니다.");
                db.update("UPDATE app_users SET enabled=? WHERE id=?",action.equals("RESTORE"),id);
            }
            case "REPORT" -> {
                Access.require(action.equals("RESOLVE"),"신고 종결 작업을 선택해 주세요.");var r=db.one("SELECT * FROM reports WHERE id=? FOR UPDATE",id);Access.require("OPEN".equals(r.get("status")),"이미 처리된 신고입니다.");
                db.update("UPDATE reports SET status='RESOLVED',resolution=? WHERE id=?",reason,id);
                activity.notify(Db.id(r,"reporter_id"),"REPORT_RESULT","신고 처리 결과",reason,"#/notifications");
            }
        }
        activity.audit(club,a,"ADMIN_"+action,type+":"+id,reason);return Map.of("ok",true);
    }
}
