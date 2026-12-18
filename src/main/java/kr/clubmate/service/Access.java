package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.springframework.stereotype.Component;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.Map;
// 로그인사용자 회원인가 운영진인가 관리자인가 조건이 틀리면 400 에러 처리
@Component
public class Access {
    private final Db db;
    public Access(Db db) { this.db=db; }
    public Actor optional() {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(auth==null||!auth.isAuthenticated()||auth instanceof AnonymousAuthenticationToken) return null;
        var u=db.maybe("SELECT id,name,platform_admin,enabled FROM app_users WHERE email=?",auth.getName());
        if(u==null||!Db.flag(u,"enabled")) return null;
        return new Actor(Db.id(u,"id"),Db.str(u,"name"),Db.flag(u,"platform_admin"));
    }
    public Actor current() {
        var a=optional();
        if(a==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"로그인이 필요합니다.");
        return a;
    }
    /** Club mutations always lock this row before events, memberships or registrations. */
    public Map<String,Object> lockClub(long clubId) {
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Club mutation requires an active transaction");
        return db.one("SELECT * FROM clubs WHERE id=? FOR UPDATE",clubId);
    }
    public Map<String,Object> member(long clubId,Actor actor) {
        var account=db.one("SELECT enabled FROM app_users WHERE id=?",actor.id());
        forbidden(Db.flag(account,"enabled"),"이용이 제한된 계정입니다.");
        var club=db.one("SELECT status FROM clubs WHERE id=?",clubId);
        forbidden("ACTIVE".equals(club.get("status")),"이 클럽은 현재 이용이 제한되어 있습니다.");
        var m=db.maybe("SELECT * FROM memberships WHERE club_id=? AND user_id=? AND status='ACTIVE'",clubId,actor.id());
        forbidden(m!=null,"클럽 가입 후 이용할 수 있습니다."); return m;
    }
    public Map<String,Object> staff(long clubId,Actor actor) {
        var m=member(clubId,actor);
        forbidden(!"MEMBER".equals(m.get("role")),"해당 클럽 운영진만 이용할 수 있습니다."); return m;
    }
    public Map<String,Object> owner(long clubId,Actor actor) {
        var m=member(clubId,actor);
        forbidden("OWNER".equals(m.get("role")),"클럽 관리자만 이용할 수 있습니다."); return m;
    }
    public static void require(boolean condition,String message) { if(!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    public static void forbidden(boolean condition,String message) { if(!condition) throw new ResponseStatusException(HttpStatus.FORBIDDEN,message); }
}
