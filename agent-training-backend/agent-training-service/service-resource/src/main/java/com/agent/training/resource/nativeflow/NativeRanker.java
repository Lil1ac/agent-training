package com.agent.training.resource.nativeflow;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** 兼容历史大端浮点向量，保留无扩展数据库的有界精确查找。 */
final class NativeRanker {
    private NativeRanker() {}

    static byte[] encode(float[] vector) {
        var bytes = ByteBuffer.allocate(vector.length * Float.BYTES);
        for (float coordinate : vector) {
            if (!Float.isFinite(coordinate)) throw new IllegalArgumentException("无效向量");
            bytes.putFloat(coordinate);
        }
        return bytes.array();
    }

    /** BYTEA 采用 Java 大端 float。只把校验过的有限 1024 维向量映射到 pgvector。 */
    static String projection(byte[] bytes) {
        if (bytes == null || bytes.length != 4096) return null;
        var buffer = ByteBuffer.wrap(bytes);
        var values = new float[1024];
        boolean nonzero = false;
        for (int i = 0; i < values.length; i++) {
            values[i] = buffer.getFloat();
            if (!Float.isFinite(values[i])) throw new IllegalArgumentException("索引向量无效");
            nonzero |= values[i] != 0;
        }
        if (!nonzero) throw new IllegalArgumentException("索引向量不能为零");
        return Arrays.toString(values);
    }

    static double similarity(byte[] encoded, float[] normalized) {
        if (encoded == null || encoded.length != normalized.length * Float.BYTES) {
            throw new IllegalArgumentException("向量维度变化，请重建知识库");
        }
        // 模型客户端对文档和问题使用相同的 L2 归一化。
        var bytes = ByteBuffer.wrap(encoded);
        double score = 0;
        for (float value : normalized) score += (double) bytes.getFloat() * value;
        if (!Double.isFinite(score)) throw new IllegalArgumentException("无效向量");
        return score;
    }
}
