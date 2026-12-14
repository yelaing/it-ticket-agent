package com.library.agent.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

@DisplayName("LLM 调用令牌桶限流测试")
class LlmRateLimiterTest {

    private StringRedisTemplate redis;

    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
    }

    @Test
    @DisplayName("Redis 返回 1 表示拿到令牌")
    void tryAcquire_shouldReturnTrue_whenLuaReturnsOne() {
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(1L);
        LlmRateLimiter limiter = new LlmRateLimiter(redis, true, 20, 20);

        assertTrue(limiter.tryAcquire());
    }

    @Test
    @DisplayName("Redis 返回 0 表示令牌不足")
    void tryAcquire_shouldReturnFalse_whenLuaReturnsZero() {
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(0L);
        LlmRateLimiter limiter = new LlmRateLimiter(redis, true, 20, 20);

        assertFalse(limiter.tryAcquire());
    }

    @Test
    @DisplayName("关闭限流时恒放行，不碰 Redis")
    void tryAcquire_shouldAlwaysAllow_whenDisabled() {
        LlmRateLimiter limiter = new LlmRateLimiter(redis, false, 20, 20);

        assertTrue(limiter.tryAcquire());
        verify(redis, never()).execute(any(RedisScript.class), anyList(), any(), any(), any());
    }

    @Test
    @DisplayName("Redis 不可用时降级本地令牌桶：容量 1、速率 0 时第二次拒绝")
    void tryAcquire_shouldFallbackToLocalBucket_whenRedisThrows() {
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new RuntimeException("connection refused"));
        LlmRateLimiter limiter = new LlmRateLimiter(redis, true, 1, 0);

        assertTrue(limiter.tryAcquire(), "本地令牌桶初始有 1 个令牌");
        assertFalse(limiter.tryAcquire(), "速率 0 时不会回填，第二次应被拒绝");
    }
}
