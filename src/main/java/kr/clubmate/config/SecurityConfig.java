package kr.clubmate.config;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.*;
import java.time.*;
import java.util.*;

@Configuration
public class SecurityConfig {
    @Bean Clock clock() { return Clock.system(ZoneId.of("Asia/Seoul")); }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean UserDetailsService userDetailsService(Db db) {
        return email->{
            var u=db.maybe("SELECT * FROM app_users WHERE email_key=LOWER(TRIM(?))",Names.normalizeEmail(email));
            if(u==null) throw new UsernameNotFoundException("로그인 정보를 확인해 주세요.");
            return User.withUsername(Db.str(u,"email")).password(Db.str(u,"password_hash"))
                .roles(Db.flag(u,"platform_admin")?"ADMIN":"USER").disabled(!Db.flag(u,"enabled")).build();
        };
    }
    @Bean public ClientRegistrationRepository clientRegistrationRepository(Environment env) {
        var registrations=new LinkedHashMap<String,ClientRegistration>();
        String callback=env.getProperty("clubmate.base-url","http://localhost:8080").replaceAll("/+$","")+"/login/oauth2/code/{registrationId}";
        String kakao=env.getProperty("clubmate.kakao-client-id","");
        if(!kakao.isBlank()) registrations.put("kakao",ClientRegistration.withRegistrationId("kakao")
            .clientId(kakao).clientSecret(env.getProperty("clubmate.kakao-client-secret",""))
            .clientAuthenticationMethod(env.getProperty("clubmate.kakao-client-secret","").isBlank()?ClientAuthenticationMethod.NONE:ClientAuthenticationMethod.CLIENT_SECRET_POST)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(callback)
            .authorizationUri("https://kauth.kakao.com/oauth/authorize").tokenUri("https://kauth.kakao.com/oauth/token")
            .userInfoUri("https://kapi.kakao.com/v2/user/me").userNameAttributeName("id").clientName("카카오").build());
        String naver=env.getProperty("clubmate.naver-client-id","");
        if(!naver.isBlank()&&!env.getProperty("clubmate.naver-client-secret","").isBlank()) registrations.put("naver",ClientRegistration.withRegistrationId("naver")
            .clientId(naver).clientSecret(env.getProperty("clubmate.naver-client-secret",""))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(callback)
            .authorizationUri("https://nid.naver.com/oauth2.0/authorize").tokenUri("https://nid.naver.com/oauth2.0/token")
            .userInfoUri("https://openapi.naver.com/v1/nid/me").userNameAttributeName("response").clientName("네이버").build());
        // 구글: openid 범위를 쓰지 않아 카카오·네이버와 같은 SocialUserService 를 거칩니다. 회원 식별값은 userinfo 의 sub.
        String google=env.getProperty("clubmate.google-client-id","");
        if(!google.isBlank()&&!env.getProperty("clubmate.google-client-secret","").isBlank()) registrations.put("google",ClientRegistration.withRegistrationId("google")
            .clientId(google).clientSecret(env.getProperty("clubmate.google-client-secret",""))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(callback).scope("profile","email")
            .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth").tokenUri("https://oauth2.googleapis.com/token")
            .userInfoUri("https://www.googleapis.com/oauth2/v3/userinfo").userNameAttributeName("sub").clientName("구글").build());
        return registrations::get;
    }
    @Bean SecurityFilterChain security(HttpSecurity http,SocialUserService social) throws Exception {
        http.authorizeHttpRequests(a->a
            .requestMatchers("/","/index.html","/app.css","/app.js","/favicon.svg","/error","/api/csrf","/api/bootstrap","/api/auth/register","/oauth2/**","/login/oauth2/**").permitAll()
            .requestMatchers(org.springframework.http.HttpMethod.GET,"/api/clubs","/api/clubs/*","/api/availability","/api/equipment","/api/gyms","/api/gyms/*").permitAll()
            .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/equipment/recommend").permitAll()
            .anyRequest().authenticated());
        http.formLogin(f->f.loginPage("/").loginProcessingUrl("/api/auth/login")
            .successHandler((req,res,auth)->json(res,200,"{\"ok\":true}"))
            .failureHandler((req,res,ex)->json(res,401,"{\"message\":\"이메일과 비밀번호를 확인해 주세요.\"}")));
        http.logout(l->l.logoutUrl("/api/auth/logout").invalidateHttpSession(true).deleteCookies("JSESSIONID")
            .logoutSuccessHandler((req,res,auth)->json(res,200,"{\"ok\":true}")));
        http.oauth2Login(o->o.loginPage("/").userInfoEndpoint(u->u.userService(social))
            .defaultSuccessUrl("/#/",true)
            // 실패 이유(카카오·네이버·구글이 돌려준 오류 코드)를 로그에 남긴 뒤 화면으로 돌려보냅니다. 토큰·비밀값은 기록하지 않습니다.
            .failureHandler((req,res,ex)->{
                String code=ex instanceof org.springframework.security.oauth2.core.OAuth2AuthenticationException oa?oa.getError().getErrorCode():ex.getClass().getSimpleName();
                org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn("소셜 로그인 실패: uri={} code={} message={}",req.getRequestURI(),code,ex.getMessage());
                res.sendRedirect("/?loginError=true");
            }));
        http.exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->json(res,401,"{\"message\":\"로그인이 필요합니다.\"}"))
            .accessDeniedHandler((req,res,ex)->json(res,403,"{\"message\":\"권한이 없거나 요청이 만료되었습니다. 새로고침 후 다시 시도해 주세요.\"}")));
        return http.build();
    }
    static void json(HttpServletResponse res,int status,String body) throws java.io.IOException {
        res.setStatus(status);res.setContentType("application/json;charset=UTF-8");res.getWriter().write(body);
    }
}
