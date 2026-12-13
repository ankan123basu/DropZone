package com.ankan.flashsale.common.ratelimit;

import com.ankan.flashsale.common.error.RateLimitedException;
import com.ankan.flashsale.common.metrics.PurchaseMetrics;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    /** Bucket4j stores binary values, so it needs a connection with a different codec from Spring's. */
    @Bean(destroyMethod = "close")
    StatefulRedisConnection<String, byte[]> rateLimitConnection(LettuceConnectionFactory factory) {
        return ((RedisClient) factory.getRequiredNativeClient())
                .connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
    }

    @Bean
    ProxyManager<String> rateLimitBuckets(StatefulRedisConnection<String, byte[]> rateLimitConnection) {
        return Bucket4jLettuce.casBasedBuilder(rateLimitConnection)
                // A full bucket is the same as no bucket, so keys disappear once they would have refilled.
                .expirationAfterWrite(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(
                        Duration.ofSeconds(10)))
                .build();
    }

    /**
     * Interceptors run after Spring Security, so the user is already known, and their exceptions reach
     * {@code GlobalExceptionHandler}, so a 429 looks like every other error.
     *
     * <p>Each limit is tied to its path here, with Spring's own matching. Comparing the raw URL in code could be
     * bypassed with an encoded form such as {@code /api/%61uth/login}.
     */
    @Bean
    WebMvcConfigurer rateLimits(RateLimiter rateLimiter, RateLimitProperties limits, PurchaseMetrics metrics) {
        // Slows down password guessing
        HandlerInterceptor auth = before(request ->
                rateLimiter.check("auth:ip:" + request.getRemoteAddr(), limits.authPerIp()));

        // The user's own limit comes first. Otherwise one user's rejected clicks would also use up the allowance of
        // everyone sharing their IP, such as a college network.
        HandlerInterceptor purchase = before(request -> {
            try {
                rateLimiter.check("purchase:user:" + request.getUserPrincipal().getName(), limits.purchasePerUser());
                rateLimiter.check("purchase:ip:" + request.getRemoteAddr(), limits.purchasePerIp());
            } catch (RateLimitedException ex) {
                metrics.count(PurchaseMetrics.RATE_LIMITED);
                throw ex;
            }
        });

        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(auth).addPathPatterns("/api/auth/**");
                registry.addInterceptor(purchase).addPathPatterns("/api/sales/*/purchase");
            }
        };
    }

    private static HandlerInterceptor before(Consumer<HttpServletRequest> check) {
        return new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                check.accept(request);
                return true;
            }
        };
    }
}
