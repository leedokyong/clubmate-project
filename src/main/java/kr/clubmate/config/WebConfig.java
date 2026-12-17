package kr.clubmate.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** /api/** 요청에만 로그 인터셉터를 붙입니다 (정적 파일 요청은 기록하지 않음). */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final RequestLogInterceptor requestLog;
    public WebConfig(RequestLogInterceptor requestLog) { this.requestLog = requestLog; }
    @Override public void addInterceptors(InterceptorRegistry registry) { registry.addInterceptor(requestLog).addPathPatterns("/api/**"); }
}
