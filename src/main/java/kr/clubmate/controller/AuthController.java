package kr.clubmate.controller;

import kr.clubmate.service.*;
import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final Db db;private final PasswordEncoder passwords;private final Clock clock;private final Access access;private final ClientRegistrationRepository providers;
    public AuthController(Db db,PasswordEncoder passwords,Clock clock,Access access,ClientRegistrationRepository providers) { this.db=db;this.passwords=passwords;this.clock=clock;this.access=access;this.providers=providers; }
    @GetMapping("/csrf") Map<String,String> csrf(CsrfToken token) { return Map.of("token",token.getToken(),"headerName",token.getHeaderName()); }
    @PostMapping("/auth/register") @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    Map<String,Object> register(@RequestBody Map<String,Object> body) {
        String name=Names.nickname(body.get("name")),email=Names.email(body.get("email")),password=Objects.toString(body.get("password"),"");
        Access.require(password.length()>=10&&password.length()<=72,"비밀번호는 10~72자로 입력해 주세요.");
        Access.require(email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"),"이메일 형식을 확인해 주세요.");
        Access.require(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72,"비밀번호는 UTF-8 72바이트 이내로 입력해 주세요.");
        Names.lock(db);Names.requireAvailable(db,"email",email,null);Names.requireAvailable(db,"nickname",name,null);
        String gender=Input.choice(body,"gender","","","MALE","FEMALE");
        long id=db.insert("INSERT INTO app_users(name,email,password_hash,region,gender,created_at) VALUES(?,?,?,?,?,?)",name,email,passwords.encode(password),Input.text(body,"region",0,100),gender,LocalDateTime.now(clock));
        return Map.of("id",id);
    }
    @GetMapping("/profile/links") List<Map<String,Object>> links() {
        return db.all("SELECT provider FROM social_accounts WHERE user_id=? ORDER BY provider",access.current().id());
    }
    @PostMapping("/profile/link/{provider}") Map<String,String> startLink(@PathVariable String provider,HttpSession session) {
        Actor actor=access.current();Access.require(providers.findByRegistrationId(provider)!=null,"설정되지 않은 소셜 로그인입니다.");
        session.setAttribute("clubmate_link",Map.of("userId",actor.id(),"provider",provider,"expiresAt",clock.millis()+300000));
        return Map.of("url","/oauth2/authorization/"+provider);
    }
    @PostMapping("/profile/unlink/{provider}") @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) Map<String,Object> unlink(@PathVariable String provider) {
        Actor actor=access.current();var user=db.one("SELECT * FROM app_users WHERE id=? FOR UPDATE",actor.id());
        long count=Db.id(db.one("SELECT COUNT(*) AS n FROM social_accounts WHERE user_id=?",actor.id()),"n");
        Access.require(count>1||!Db.str(user,"email").endsWith("@social.clubmate.local"),"마지막 로그인 수단은 해제할 수 없습니다. 다른 소셜 계정을 먼저 연결해 주세요.");
        Access.require(db.update("DELETE FROM social_accounts WHERE user_id=? AND provider=?",actor.id(),provider)>0,"연결된 소셜 계정이 없습니다.");
        activityLinkAudit(actor,provider);return Map.of("ok",true);
    }
    private void activityLinkAudit(Actor actor,String provider) {
        db.insert("INSERT INTO audit_logs(actor_id,action,target,details,created_at) VALUES(?,'SOCIAL_UNLINKED',?,'본인 소셜 계정 연결 해제',?)",actor.id(),provider,LocalDateTime.now(clock));
    }
}
