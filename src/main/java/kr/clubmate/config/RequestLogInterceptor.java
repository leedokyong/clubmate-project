package kr.clubmate.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * API 요청 로그 (강의 12장: 인터셉터를 이용한 로그 기록).
 * 요청이 컨트롤러에 들어가기 전(preHandle)에 시작 시각을 적고, 끝난 뒤(afterCompletion)에
 * "PUT /api/clubs/3 → 200 (12ms) user=owner@clubmate.local" 처럼 한 줄을 남깁니다.
 * 요청 본문(비밀번호 등)은 기록하지 않습니다.
 */
@Component
public class RequestLogInterceptor implements HandlerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(RequestLogInterceptor.class);
    private static final String STARTED = RequestLogInterceptor.class.getName() + ".started";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(STARTED, System.nanoTime());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Object started = request.getAttribute(STARTED);
        long ms = started instanceof Long t ? (System.nanoTime() - t) / 1_000_000 : -1;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String user = auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()) ? "-" : auth.getName();
        int status = response.getStatus();
        if (status >= 500) log.error("{} {} → {} ({}ms) user={}", request.getMethod(), request.getRequestURI(), status, ms, user);
        else if (status >= 400) log.warn("{} {} → {} ({}ms) user={}", request.getMethod(), request.getRequestURI(), status, ms, user);
        else log.info("{} {} → {} ({}ms) user={}", request.getMethod(), request.getRequestURI(), status, ms, user);
    }
}
