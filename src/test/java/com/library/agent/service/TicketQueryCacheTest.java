package com.library.agent.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@DisplayName("工单查询缓存（cache aside）测试")
class TicketQueryCacheTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    @DisplayName("命中时返回缓存内容")
    void get_shouldReturnCachedValue_whenHit() {
        when(ops.get("ticket:query:IT-2026-000123")).thenReturn("cached");

        TicketQueryCache cache = new TicketQueryCache(redis, true, Duration.ofMinutes(5));

        assertEquals("cached", cache.get("IT-2026-000123"));
    }

    @Test
    @DisplayName("未命中返回 null")
    void get_shouldReturnNull_whenMiss() {
        TicketQueryCache cache = new TicketQueryCache(redis, true, Duration.ofMinutes(5));

        assertNull(cache.get("IT-2026-000123"));
    }

    @Test
    @DisplayName("Redis 异常时降级返回 null，不向上抛")
    void get_shouldDegrade_whenRedisFails() {
        when(ops.get(anyString())).thenThrow(new RuntimeException("connection refused"));

        TicketQueryCache cache = new TicketQueryCache(redis, true, Duration.ofMinutes(5));

        assertNull(cache.get("IT-2026-000123"));
    }

    @Test
    @DisplayName("put 使用 5 分钟 TTL，evict 删除对应 key")
    void putAndEvict_shouldUseTtlAndDeleteKey() {
        TicketQueryCache cache = new TicketQueryCache(redis, true, Duration.ofMinutes(5));

        cache.put("IT-2026-000123", "payload");
        cache.evict("IT-2026-000123");

        verify(ops).set("ticket:query:IT-2026-000123", "payload", Duration.ofMinutes(5));
        verify(redis).delete("ticket:query:IT-2026-000123");
    }

    @Test
    @DisplayName("关闭时完全不碰 Redis")
    void disabled_shouldNotTouchRedis() {
        TicketQueryCache cache = new TicketQueryCache(redis, false, Duration.ofMinutes(5));

        assertNull(cache.get("IT-2026-000123"));
        cache.put("IT-2026-000123", "payload");
        cache.evict("IT-2026-000123");

        verify(ops, never()).get(any());
        verify(ops, never()).set(any(), any(), any(Duration.class));
        verify(redis, never()).delete(anyString());
    }

    @Test
    @DisplayName("put 失败不抛异常")
    void put_shouldSwallowRedisFailure() {
        doThrow(new RuntimeException("down")).when(ops).set(anyString(), anyString(), any(Duration.class));

        TicketQueryCache cache = new TicketQueryCache(redis, true, Duration.ofMinutes(5));
        cache.put("IT-2026-000123", "payload");

        verify(ops).set(anyString(), anyString(), any(Duration.class));
    }
}
