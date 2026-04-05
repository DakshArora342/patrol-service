package in.copmap.patrol.web.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyInterceptor implements HandlerInterceptor {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final String PROCESSING_SENTINEL = "__PROCESSING__";
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

    private static final Set<String> IDEMPOTENT_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {

        // Only intercept state-mutating methods
        if (!IDEMPOTENT_METHODS.contains(request.getMethod())) {
            return true;
        }

        String idempotencyKey = request.getHeader(IDEMPOTENCY_HEADER);

        // If client didn't send the header, let request through.
        // We log a warning so we can track which client versions are non-compliant.
        if (!StringUtils.hasText(idempotencyKey)) {
            log.warn("Mutating request without Idempotency-Key: {} {} officerId={}",
                     request.getMethod(), request.getRequestURI(),
                     request.getHeader("X-Officer-Id"));
            return true;
        }

        String redisKey = "idempotency:" + idempotencyKey;

        try {
            String cachedValue = redisTemplate.opsForValue().get(redisKey);

            if (cachedValue == null) {
                // First time seeing this key — mark as processing and let it through
                redisTemplate.opsForValue().set(redisKey, PROCESSING_SENTINEL, IDEMPOTENCY_TTL);
                // Store the key in request attribute so afterCompletion can update it
                request.setAttribute("idempotency_redis_key", redisKey);
                return true;
            }

            if (PROCESSING_SENTINEL.equals(cachedValue)) {
                // Another thread is currently processing this exact request.
                // Return 202 Accepted — client should retry after a short delay.
                response.setStatus(HttpStatus.ACCEPTED.value());
                response.setContentType("application/json");
                response.getWriter().write("{\"status\":\"processing\",\"message\":\"Request is being processed. Retry in a moment.\"}");
                return false;
            }

            // We have a cached response — replay it exactly
            CachedResponse cached = objectMapper.readValue(cachedValue, CachedResponse.class);
            log.debug("Idempotency hit for key={} returning cached status={}", idempotencyKey, cached.status);

            response.setStatus(cached.status);
            response.setContentType("application/json");
            response.getWriter().write(cached.body);
            return false; // short-circuit — don't invoke the controller

        } catch (Exception e) {
            // Redis failure: don't block the operation, but alert monitoring
            log.error("Idempotency Redis error — allowing request through: key={} error={}",
                      idempotencyKey, e.getMessage());
            return true;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        String redisKey = (String) request.getAttribute("idempotency_redis_key");
        if (redisKey == null) return;

        // The response body must have been wrapped by ContentCachingResponseWrapper
        // in a filter upstream; without wrapping, we can't capture the body.
        if (response instanceof ContentCachingResponseWrapper wrapper) {
            try {
                String body = new String(wrapper.getContentAsByteArray());
                CachedResponse cached = new CachedResponse(response.getStatus(), body);
                String serialized = objectMapper.writeValueAsString(cached);
                // Update the sentinel with the real response, preserve TTL
                redisTemplate.opsForValue().set(redisKey, serialized, IDEMPOTENCY_TTL);
            } catch (IOException e) {
                log.error("Failed to cache idempotency response for key={}: {}", redisKey, e.getMessage());
                // Clean up the sentinel so retries don't get stuck on PROCESSING
                redisTemplate.delete(redisKey);
            }
        }
    }

    /** Minimal structure stored in Redis per idempotency key. */
    record CachedResponse(int status, String body) {}
}