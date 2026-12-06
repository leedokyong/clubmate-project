package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.user.*;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SocialConcurrencyTests {
    TestDatabases database; Db db; SocialUserService social;
    @BeforeEach void setup() {
        database=TestDatabases.open();db=database.db();
        var target=new FakeSocial(db);
        var proxy=new ProxyFactory(target);proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(database.dataSource()),new AnnotationTransactionAttributeSource()));
        social=(SocialUserService)proxy.getProxy();
    }
    @AfterEach void close() { database.close(); }
    @RepeatedTest(3) void simultaneousFirstSocialLoginsCreateOneAccountWithoutOrphans() throws Exception {
        ExecutorService executor=Executors.newFixedThreadPool(12);CountDownLatch start=new CountDownLatch(1);
        List<Future<String>> results=new ArrayList<>();
        try {
            for(int i=0;i<12;i++) results.add(executor.submit(()->{start.await();return social.loadUser(request()).getName();}));
            start.countDown();Set<String> names=new HashSet<>();
            for(var result:results) names.add(result.get(20,TimeUnit.SECONDS));
            assertEquals(1,names.size());
            assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM app_users"),"n"));
            assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM social_accounts"),"n"));
        } finally { executor.shutdownNow(); }
    }
    @Test void googleLoginUsesSubAsTheIdentityAndCreatesOneAccount() {
        var google=new FakeSocial(db){@Override protected OAuth2User fetchUser(OAuth2UserRequest request){
            Map<String,Object> attrs=Map.of("sub","google-subject-1","name","구글 사용자","email","someone@example.com");
            return new DefaultOAuth2User(List.of(new OAuth2UserAuthority("ROLE_USER",attrs)),attrs,"sub");}};
        var proxy=new ProxyFactory(google);proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(database.dataSource()),new AnnotationTransactionAttributeSource()));
        var service=(SocialUserService)proxy.getProxy();
        String first=service.loadUser(request("google","sub")).getName(),again=service.loadUser(request("google","sub")).getName();
        assertEquals(first,again);
        var row=db.one("SELECT s.provider,s.subject,u.name FROM social_accounts s JOIN app_users u ON u.id=s.user_id");
        assertEquals("google",row.get("provider"));assertEquals("google-subject-1",row.get("subject"));assertEquals("구글 사용자",row.get("name"));
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM app_users"),"n"));
    }
    static OAuth2UserRequest request(String provider,String nameAttribute) {
        var registration=ClientRegistration.withRegistrationId(provider).clientId("unit-test")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri("http://localhost/callback")
            .authorizationUri("https://example.invalid/authorize").tokenUri("https://example.invalid/token")
            .userInfoUri("https://example.invalid/me").userNameAttributeName(nameAttribute).build();
        return new OAuth2UserRequest(registration,new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,"not-a-real-token",Instant.now(),Instant.now().plusSeconds(600)));
    }
    static OAuth2UserRequest request() {
        var registration=ClientRegistration.withRegistrationId("kakao").clientId("unit-test")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri("http://localhost/callback")
            .authorizationUri("https://example.invalid/authorize").tokenUri("https://example.invalid/token")
            .userInfoUri("https://example.invalid/me").userNameAttributeName("id").build();
        return new OAuth2UserRequest(registration,new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,"not-a-real-token",Instant.now(),Instant.now().plusSeconds(600)));
    }
    static class FakeSocial extends SocialUserService {
        FakeSocial(Db db) { super(db,new BCryptPasswordEncoder(4),Clock.systemUTC()); }
        @Override protected OAuth2User fetchUser(OAuth2UserRequest request) {
            Map<String,Object> attrs=Map.of("id","same-external-subject","properties",Map.of("nickname","동시 로그인"));
            return new DefaultOAuth2User(List.of(new OAuth2UserAuthority("ROLE_USER",attrs)),attrs,"id");
        }
    }
}
