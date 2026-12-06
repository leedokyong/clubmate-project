package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.config.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import static org.junit.jupiter.api.Assertions.*;

class SecurityConfigTests {
    @Test void providersRemainDisabledWithoutCredentials() {
        var repo=new SecurityConfig().clientRegistrationRepository(new MockEnvironment());
        assertNull(repo.findByRegistrationId("kakao"));assertNull(repo.findByRegistrationId("naver"));
    }
    @Test void redirectsUseConfiguredPublicOriginAndNaverNeedsBothCredentials() {
        var env=new MockEnvironment().withProperty("clubmate.base-url","https://club.example.com/").withProperty("clubmate.kakao-client-id","test-id").withProperty("clubmate.naver-client-id","test-naver");
        var repo=new SecurityConfig().clientRegistrationRepository(env);
        assertEquals("https://club.example.com/login/oauth2/code/{registrationId}",repo.findByRegistrationId("kakao").getRedirectUri());
        assertEquals(ClientAuthenticationMethod.NONE,repo.findByRegistrationId("kakao").getClientAuthenticationMethod());
        assertNull(repo.findByRegistrationId("naver"));
        env.withProperty("clubmate.naver-client-secret","test-secret");
        assertNotNull(new SecurityConfig().clientRegistrationRepository(env).findByRegistrationId("naver"));
    }
    @Test void googleNeedsBothCredentialsAndUsesTheSharedSocialUserFlow() {
        var env=new MockEnvironment().withProperty("clubmate.google-client-id","test-google");
        assertNull(new SecurityConfig().clientRegistrationRepository(env).findByRegistrationId("google"));
        env.withProperty("clubmate.google-client-secret","test-secret");
        var google=new SecurityConfig().clientRegistrationRepository(env).findByRegistrationId("google");
        assertNotNull(google);
        assertEquals("http://localhost:8080/login/oauth2/code/{registrationId}",google.getRedirectUri());
        // openid 범위가 있으면 Spring 이 OIDC 경로로 보내 SocialUserService 를 건너뛰므로 넣지 않습니다.
        assertEquals(java.util.Set.of("profile","email"),google.getScopes());
        assertEquals("sub",google.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName());
    }
}
