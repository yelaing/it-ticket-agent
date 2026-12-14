package com.library.agent.service;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 工单查询结果缓存（cache aside）。
 *
 * <p>key 形如 {@code ticket:query:IT-2026-000123}，TTL 默认 5 分钟。
 * 写后删除（evict）而不是更新：更新会让两个并发写者互相覆盖，
 * 删除后下一次查询从数据库读到最新值再回填。</p>
 *
 * <p>Redis 不可用时静默降级为直查数据库——缓存是性能优化，不是正确性依赖。</p>
 */
@Service
public class TicketQueryCache {

    private static final Logger log = LoggerFactory.getLogger(TicketQueryCache.class);
    private static final String KEY_PREFIX = "ticket:query:";

    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final Duration ttl;

    public TicketQueryCache(StringRedisTemplate redis,
                            @Value("${library.cache.redis-enabled:true}") boolean enabled,
                            @Value("${library.cache.ttl:5m}") Duration ttl) {
        this.redis = redis;
        this.enabled = enabled;
        this.ttl = ttl;
    }

    /** 命中返回缓存内容；未命中或 Redis 异常返回 null。 */
    public String get(String ticketNo) {
        if (!enabled) {
            return null;
        }
        try {
            return redis.opsForValue().get(KEY_PREFIX + ticketNo);
        } catch (RuntimeException e) {
            log.debug("Redis 读失败，降级直查数据库: {}", e.getMessage());
            return null;
        }
    }

    /** 回填缓存。失败不影响主流程。 */
    public void put(String ticketNo, String payload) {
        if (!enabled) {
            return;
        }
        try {
            redis.opsForValue().set(KEY_PREFIX + ticketNo, payload, ttl);
        } catch (RuntimeException e) {
            log.debug("Redis 写失败: {}", e.getMessage());
        }
    }

    /** 工单变更后删除缓存，保证下一次查询读到最新值。 */
    public void evict(String ticketNo) {
        if (!enabled) {
            return;
        }
        try {
            redis.delete(KEY_PREFIX + ticketNo);
        } catch (RuntimeException e) {
            log.debug("Redis 删除失败: {}", e.getMessage());
        }
    }
}
