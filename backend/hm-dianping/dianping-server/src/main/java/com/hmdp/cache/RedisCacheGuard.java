package com.hmdp.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmdp.utils.RedisConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Redis 缓存基础组件：统一封装序列化、TTL 抖动、互斥重建、版本号与故障降级。
 * <p>
 * Redis 不可用时读操作降级为直接查库，写缓存/加锁失败只记录告警，不影响业务返回。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisCacheGuard {

    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 读取缓存，未命中或 Redis 异常时返回 null。
     */
    public <T> T get(String key, TypeReference<T> type) {
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (json == null) {
                return null;
            }
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.warn("读取缓存失败，降级查库 key={}", key, e);
            return null;
        }
    }

    /**
     * 写入缓存，TTL 附加最多 10% 的随机抖动，避免同一时刻大量 key 集体过期。
     */
    public void set(String key, Object value, Duration ttl) {
        try {
            long base = Math.max(1, ttl.toSeconds());
            long jitter = ThreadLocalRandom.current().nextLong(base / 10 + 1);
            stringRedisTemplate.opsForValue()
                    .set(key, objectMapper.writeValueAsString(value), Duration.ofSeconds(base + jitter));
        } catch (Exception e) {
            log.warn("写入缓存失败 key={}", key, e);
        }
    }

    /**
     * 缓存旁路读取：未命中时只允许一个线程重建缓存，其余线程短暂等待后重试；
     * 空结果使用更短 TTL 缓存，防止缓存穿透。
     */
    public <T> T readThrough(String key, TypeReference<T> type, Duration ttl, Duration emptyTtl,
                             Predicate<T> empty, Supplier<T> loader) {
        T cached = get(key, type);
        if (cached != null) {
            return cached;
        }

        String lockKey = RedisConstants.LOCK_CACHE_KEY + key;
        String token = tryLock(lockKey);
        if (token != null) {
            try {
                cached = get(key, type);
                if (cached != null) {
                    return cached;
                }
                T value = loader.get();
                if (value != null) {
                    set(key, value, empty.test(value) ? emptyTtl : ttl);
                }
                return value;
            } finally {
                unlock(lockKey, token);
            }
        }

        // 未抢到锁：给持锁线程 50ms 回填时间，仍未命中则直接查库，避免无限等待
        sleepQuietly();
        cached = get(key, type);
        return cached != null ? cached : loader.get();
    }

    /**
     * 读取分页缓存版本号；Redis 异常时返回 0，配合 get/set 降级仍可正常查库。
     */
    public long currentVersion(String versionKey) {
        try {
            String value = stringRedisTemplate.opsForValue().get(versionKey);
            return value == null ? 0L : Long.parseLong(value);
        } catch (Exception e) {
            log.warn("读取缓存版本号失败 key={}", versionKey, e);
            return 0L;
        }
    }

    /**
     * 递增版本号，使所有携带旧版本号的分页缓存逻辑失效。
     */
    public void bumpVersion(String versionKey) {
        try {
            stringRedisTemplate.opsForValue().increment(versionKey);
        } catch (Exception e) {
            log.warn("递增缓存版本号失败 key={}", versionKey, e);
        }
    }

    /**
     * 缓存 key 中使用的摘要，避免搜索词过长或包含特殊字符。
     */
    public static String md5(String value) {
        return DigestUtils.md5DigestAsHex(value.getBytes(StandardCharsets.UTF_8));
    }

    private String tryLock(String lockKey) {
        try {
            String token = UUID.randomUUID().toString();
            Boolean acquired = stringRedisTemplate.opsForValue()
                    .setIfAbsent(lockKey, token, Duration.ofSeconds(RedisConstants.LOCK_CACHE_TTL));
            return Boolean.TRUE.equals(acquired) ? token : null;
        } catch (Exception e) {
            log.warn("获取缓存重建锁失败 key={}", lockKey, e);
            return null;
        }
    }

    private void unlock(String lockKey, String token) {
        try {
            stringRedisTemplate.execute(UNLOCK_SCRIPT, Collections.singletonList(lockKey), token);
        } catch (Exception e) {
            log.warn("释放缓存重建锁失败 key={}", lockKey, e);
        }
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
