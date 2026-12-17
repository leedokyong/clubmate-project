package kr.clubmate.controller;

import kr.clubmate.domain.*;
import kr.clubmate.dto.RegisterRequest;
import kr.clubmate.service.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import java.time.Clock;
import java.util.*;

/** 회원가입 · CSRF 토큰 · 소셜 계정 연결 API. 로그인/로그아웃 자체는 SecurityConfig 가 처리합니다. */
@RestController
@RequestMapping("/api")
public class AuthController {
    private final AccountService accounts; private final Access access; private final Clock clock; private final ClientRegistrationRepository providers;
    public AuthController(AccountService accounts,Access access,Clock clock,ClientRegistrationRepository providers) { this.accounts=accounts;this.access=access;this.clock=clock;this.providers=providers; }

    @GetMapping("/csrf") public Map<String,String> csrf(CsrfToken token) { return Map.of("token",token.getToken(),"headerName",token.getHeaderName()); }
    @PostMapping("/auth/register") public Map<String,Object> register(@Valid @RequestBody RegisterRequest body) { return accounts.register(body); }
    @GetMapping("/profile/links") public List<Map<String,Object>> links() { return accounts.links(); }
    @PostMapping("/profile/links/{provider}") public Map<String,String> startLink(@PathVariable String provider,HttpSession session) {
        Actor actor=access.current();Access.require(providers.findByRegistrationId(provider)!=null,"설정되지 않은 소셜 로그인입니다.");
        session.setAttribute("clubmate_link",Map.of("userId",actor.id(),"provider",provider,"expiresAt",clock.millis()+300000));
        return Map.of("url","/oauth2/authorization/"+provider);
    }
    @DeleteMapping("/profile/links/{provider}") public Map<String,Object> unlink(@PathVariable String provider) { return accounts.unlink(provider); }
}
