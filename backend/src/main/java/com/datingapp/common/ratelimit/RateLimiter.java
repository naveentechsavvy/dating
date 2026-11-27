package com.datingapp.common.ratelimit;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Fixed-window counters in Valkey, shared by all backend instances.
 * Keys are hashed so that identifiers such as email addresses are not stored in the cache in plain text.
 */
@Component
public class RateLimiter {

    private static final String PREFIX = "rl:";

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Counts one request and throws {@link ErrorCode#RATE_LIMITED} once more than {@code limit} occur in the window. */
    public void consume(String bucket, String key, int limit, Duration window) {
        if (increment(bucket, key, window) > limit) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
    }

    /** Throws {@link ErrorCode#RATE_LIMITED} if {@code limit} events were already recorded, without counting this one. */
    public void checkNotExceeded(String bucket, String key, int limit) {
        String value = redis.opsForValue().get(redisKey(bucket, key));
        if (value != null && Long.parseLong(value) >= limit) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
    }

    /** Records one event (for example a failed login) in the window. */
    public void record(String bucket, String key, Duration window) {
        increment(bucket, key, window);
    }

    public void reset(String bucket, String key) {
        redis.delete(redisKey(bucket, key));
    }

    private long increment(String bucket, String key, Duration window) {
        String redisKey = redisKey(bucket, key);
        Long count = redis.opsForValue().increment(redisKey);
        if (count != null && count == 1) {
            redis.expire(redisKey, window);
        }
        return count == null ? 0 : count;
    }

    private static String redisKey(String bucket, String key) {
        return PREFIX + bucket + ":" + sha256(key);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
