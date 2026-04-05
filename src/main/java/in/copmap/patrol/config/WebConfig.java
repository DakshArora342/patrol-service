package in.copmap.patrol.config;

import java.io.IOException;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.ContentCachingResponseWrapper;

import in.copmap.patrol.web.interceptor.IdempotencyInterceptor;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final IdempotencyInterceptor idempotencyInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(idempotencyInterceptor)
            .addPathPatterns("/api/**")
            // Exclude read-only endpoints — they're naturally idempotent
            .excludePathPatterns("/api/patrols", "/api/patrols/*")
            .order(1);
    }

    /**
     * Response wrapper filter — must run BEFORE the interceptor
     * so that the response is wrapped when afterCompletion() fires.
     */
    @Bean
    Filter contentCachingFilter() {
        return new Filter() {
            @Override
            public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                ContentCachingResponseWrapper wrapper =
                    new ContentCachingResponseWrapper((HttpServletResponse) response);
                chain.doFilter(request, wrapper);
                // Copy buffered response to the actual output stream
                wrapper.copyBodyToResponse();
            }
        };
    }
}