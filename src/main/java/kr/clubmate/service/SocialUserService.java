package kr.clubmate.service;

import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.security.oauth2.client.userinfo.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.user.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.time.*;
// 카카오 네이버 루글 로그인 소셜정보로 회원을 찾거나 처음이면 생성
@Service
public class SocialUserService implements OAuth2UserService<OAuth2UserRequest,OAuth2User> {
    private final Db db; private final PasswordEncoder passwords; private final Clock clock;
    private final DefaultOAuth2UserService delegate=new DefaultOAuth2UserService();
    public SocialUserService(Db db,PasswordEncoder passwords,Clock clock) { this.db=db;this.passwords=passwords;this.clock=clock; }
    @Override @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User external=fetchUser(request);
        String provider=request.getClientRegistration().getRegistrationId();
        Map<String,Object> attrs=external.getAttributes();
        Map<?,?> profile="naver".equals(provider)&&attrs.get("response") instanceof Map<?,?> m?m:attrs;
        String subject=Objects.toString(profile.get("google".equals(provider)?"sub":"id"),"");
        if(subject.isBlank()) throw new OAuth2AuthenticationException(new OAuth2Error("invalid_user"));
        // Lock before reading the identity. Simultaneous first logins must create one account.
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='SOCIAL_LOGIN' FOR UPDATE");
        var account=db.maybe("SELECT u.* FROM social_accounts s JOIN app_users u ON u.id=s.user_id WHERE s.provider=? AND s.subject=?",provider,subject);
        Long linkUser=null;
        var context=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if(context instanceof org.springframework.web.context.request.ServletRequestAttributes servlet) {
            var session=servlet.getRequest().getSession(false);
            if(session!=null&&session.getAttribute("clubmate_link") instanceof Map<?,?> pending) {
                session.removeAttribute("clubmate_link");
                if(provider.equals(pending.get("provider"))&&pending.get("expiresAt") instanceof Number expiry&&expiry.longValue()>clock.millis())
                    linkUser=((Number)pending.get("userId")).longValue();
            }
        }
        if(linkUser!=null) {
            var target=db.one("SELECT * FROM app_users WHERE id=? FOR UPDATE",linkUser);
            if(!Db.flag(target,"enabled")) throw new OAuth2AuthenticationException(new OAuth2Error("account_disabled"));
            if(account!=null&&Db.id(account,"id")!=linkUser) throw new OAuth2AuthenticationException(new OAuth2Error("account_already_linked"));
            if(account==null) {
                if(db.maybe("SELECT id FROM social_accounts WHERE user_id=? AND provider=?",linkUser,provider)!=null)
                    throw new OAuth2AuthenticationException(new OAuth2Error("provider_already_linked"));
                db.insert("INSERT INTO social_accounts(user_id,provider,subject) VALUES(?,?,?)",linkUser,provider,subject);
                db.insert("INSERT INTO audit_logs(actor_id,action,target,details,created_at) VALUES(?,'SOCIAL_LINKED',?,'본인 소셜 계정 연결',?)",linkUser,provider,LocalDateTime.now(clock));
            }
            account=target;
        } else if(account==null) {
            String name=Objects.toString(profile.get("name"),Objects.toString(profile.get("nickname"),"새 운동친구"));
            if("kakao".equals(provider)&&attrs.get("properties") instanceof Map<?,?> p) name=Objects.toString(p.get("nickname"),name);
            Names.lock(db);name=Names.uniqueNickname(db,name);
            String email=provider+"_"+UUID.randomUUID()+"@social.clubmate.local";
            long id=db.insert("INSERT INTO app_users(name,email,password_hash,created_at) VALUES(?,?,?,?)",name,email,passwords.encode(UUID.randomUUID().toString()),LocalDateTime.now(clock));
            db.insert("INSERT INTO social_accounts(user_id,provider,subject) VALUES(?,?,?)",id,provider,subject);
            account=db.one("SELECT * FROM app_users WHERE id=?",id);
        }
        if(!Db.flag(account,"enabled")) throw new OAuth2AuthenticationException(new OAuth2Error("account_disabled"));
        var mapped=new HashMap<String,Object>(attrs);mapped.put("clubmate_email",account.get("email"));
        return new DefaultOAuth2User(List.of(new OAuth2UserAuthority("ROLE_USER",mapped)),mapped,"clubmate_email");
    }
    protected OAuth2User fetchUser(OAuth2UserRequest request) { return delegate.loadUser(request); }
}
