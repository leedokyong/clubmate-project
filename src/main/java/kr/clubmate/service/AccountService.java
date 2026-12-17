package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;
import kr.clubmate.dto.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

/** 회원가입과 소셜 계정 연결 해제. */
@Service
public class AccountService {
    private static final Logger log=LoggerFactory.getLogger(AccountService.class);
    private final Db db; private final PasswordEncoder passwords; private final Clock clock; private final Access access;
    public AccountService(Db db,PasswordEncoder passwords,Clock clock,Access access) { this.db=db;this.passwords=passwords;this.clock=clock;this.access=access; }

    /** 형식 검사(@Valid)를 통과한 요청에 대해 닉네임 · 이메일 중복을 확인하고 가입시킵니다. 비밀번호는 BCrypt 해시로만 저장합니다. */
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> register(RegisterRequest body) {
        String name=Names.nickname(body.name()),email=Names.email(body.email()),password=body.password();
        Access.require(email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"),"이메일 형식을 확인해 주세요.");
        Access.require(password.getBytes(StandardCharsets.UTF_8).length<=72,"비밀번호는 UTF-8 72바이트 이내로 입력해 주세요.");
        Names.lock(db);Names.requireAvailable(db,"email",email,null);Names.requireAvailable(db,"nickname",name,null);
        long id=db.insert("INSERT INTO app_users(name,email,password_hash,region,gender,created_at) VALUES(?,?,?,?,?,?)",name,email,passwords.encode(password),Input.clean(body.region()),Input.or(body.gender(),""),LocalDateTime.now(clock));
        log.info("회원가입: user={}",id);
        return Map.of("id",id);
    }
    public List<Map<String,Object>> links() {
        return db.all("SELECT provider FROM social_accounts WHERE user_id=? ORDER BY provider",access.current().id());
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> unlink(String provider) {
        Actor actor=access.current();var user=db.one("SELECT * FROM app_users WHERE id=? FOR UPDATE",actor.id());
        long count=Db.id(db.one("SELECT COUNT(*) AS n FROM social_accounts WHERE user_id=?",actor.id()),"n");
        Access.require(count>1||!Db.str(user,"email").endsWith("@social.clubmate.local"),"마지막 로그인 수단은 해제할 수 없습니다. 다른 소셜 계정을 먼저 연결해 주세요.");
        Access.require(db.update("DELETE FROM social_accounts WHERE user_id=? AND provider=?",actor.id(),provider)>0,"연결된 소셜 계정이 없습니다.");
        db.insert("INSERT INTO audit_logs(actor_id,action,target,details,created_at) VALUES(?,'SOCIAL_UNLINKED',?,'본인 소셜 계정 연결 해제',?)",actor.id(),provider,LocalDateTime.now(clock));
        return Map.of("ok",true);
    }
}
