package kr.clubmate.config;

import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Component
public class AdminBootstrap implements CommandLineRunner {
    private final Db db;private final Environment env;private final PasswordEncoder passwords;private final Clock clock;
    public AdminBootstrap(Db db,Environment env,PasswordEncoder passwords,Clock clock) { this.db=db;this.env=env;this.passwords=passwords;this.clock=clock; }
    @Override @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public void run(String...args) {
        String email=env.getProperty("clubmate.bootstrap-admin-email","").trim().toLowerCase(Locale.ROOT),password=env.getProperty("clubmate.bootstrap-admin-password","");
        if(email.isBlank()&&password.isBlank()) return;
        if(email.isBlank()||password.length()<12||password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) throw new IllegalStateException("최초 관리자 이메일과 12자 이상, 72바이트 이내 비밀번호를 설정해 주세요.");
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='ADMIN_BOOTSTRAP' FOR UPDATE");
        email=Names.email(email);Names.lock(db);
        var existing=db.maybe("SELECT id,platform_admin FROM app_users WHERE email_key=LOWER(TRIM(?))",email);
        if(existing==null) db.insert("INSERT INTO app_users(name,email,password_hash,platform_admin,created_at) VALUES(?,?,?,TRUE,?)",Names.uniqueNickname(db,"서비스 관리자"),email,passwords.encode(password),LocalDateTime.now(clock));
        else if(!Db.flag(existing,"platform_admin")) throw new IllegalStateException("이미 존재하는 일반회원 이메일로 최초 관리자를 생성할 수 없습니다.");
    }
}
