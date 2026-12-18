package com.agent.training.resource.archive;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ObjectTransfer {
    private final ObjectBucket bucket;

    public static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 不可用", unavailable);
        }
    }

    static String key(String scope, UUID id, String sum) {
        return scope + "/" + id + "/" + sum;
    }

    String copy(String scope, UUID id, String sum, byte[] bytes) {
        verify(bytes, bytes.length, sum);
        var key = key(scope, id, sum);
        bucket.put(key, bytes);
        // ETag 在分片、加密或不同厂商间语义不同，统一按回读内容验收。
        load(key, bytes.length, sum);
        return key;
    }

    byte[] load(String key, long size, String sum) {
        if (size < 0 || size > 25L * 1024 * 1024) throw new IllegalStateException("原件大小超限");
        return verify(bucket.read(key, (int) size), size, sum);
    }

    static byte[] verify(byte[] bytes, long size, String sum) {
        if (bytes == null || bytes.length != size || !digest(bytes).equals(sum)) {
            throw new IllegalStateException("原件校验失败");
        }
        return bytes;
    }
}
