package com.library.agent.service;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * LLM 调用令牌桶限流。
 *
 * <p>Redis 侧用一段 Lua 脚本做「取令牌 + 回填时间戳」的原子操作。
 * 单靠 INCR + EXPIRE 只能做固定窗口计数，做不了令牌桶（桶容量决定允许的突发量）。
 * 多实例部署时所有实例共享同一把桶——本地的 Guava RateLimiter 做不到这一点。</p>
 *
 * <p>Redis 不可用时降级为进程内令牌桶，限流组件故障不能把整个服务拖死。</p>
 */
@Service
public class LlmRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(LlmRateLimiter.class);
    private static final String KEY = "ratelimit:llm";
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    /** 令牌桶：tokens 上限 capacity，按 rate/秒 回填，取 1 个令牌。返回 1 表示成功，0 表示无令牌。 */
    private static final String LUA = """
            local key = KEYS[1]
            local capacity = tonumber(ARGV[1])
            local rate = tonumber(ARGV[2])
            local now = tonumber(ARGV[3])
            local data = redis.call('HMGET', key, 'tokens', 'ts')
            local tokens = tonumber(data[1])
            local ts = tonumber(data[2])
            if tokens == nil then
                tokens = capacity
                ts = now
            end
            tokens = math.min(capacity, tokens + (now - ts) / 1000.0 * rate)
            local ok = 0
            if tokens >= 1 then
                tokens = tokens - 1
                ok = 1
            end
            redis.call('HMSET', key, 'tokens', tokens, 'ts', now)
            redis.call('PEXPIRE', key, math.ceil(capacity / rate * 2000))
            return ok
            """;
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>(LUA, Long.class);

    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final double capacity;
    private final double ratePerSecond;

    /** Redis 不可用时的兜底：进程内令牌桶（单实例语义）。 */
    private double localTokens;
    private long localLastRefillNanos = System.nanoTime();

    public LlmRateLimiter(StringRedisTemplate redis,
                          @Value("${library.ratelimit.enabled:true}") boolean enabled,
                          @Value("${library.ratelimit.capacity:20}") double capacity,
                          @Value("${library.ratelimit.rate-per-second:20}") double ratePerSecond) {
        this.redis = redis;
        this.enabled = enabled;
        this.capacity = capacity;
        this.ratePerSecond = ratePerSecond;
        this.localTokens = capacity;
    }

    /** 取一个令牌；拿不到返回 false，由调用方转成 429。 */
    public boolean tryAcquire() {
        if (!enabled) {
            return true;
        }
        try {
            Long ok = redis.execute(SCRIPT, List.of(KEY),
                    String.valueOf(capacity), String.valueOf(ratePerSecond),
                    String.valueOf(System.currentTimeMillis()));
            return ok != null && ok == 1L;
        } catch (RuntimeException e) {
            log.warn("Redis 限流不可用，降级本地令牌桶: {}", e.getMessage());
            return tryAcquireLocal();
        }
    }

    private synchronized boolean tryAcquireLocal() {
        long now = System.nanoTime();
        double elapsedSec = (now - localLastRefillNanos) / (double) NANOS_PER_SECOND;
        localTokens = Math.min(capacity, localTokens + elapsedSec * ratePerSecond);
        localLastRefillNanos = now;
        if (localTokens >= 1) {
            localTokens -= 1;
            return true;
        }
        return false;
    }
}
