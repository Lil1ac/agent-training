package com.agent.training.resource.archive;

import io.minio.*;
import okhttp3.OkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Configuration
class StorageConfiguration {
    @Bean
    ObjectBucket bucket(@Value("${workflow.storage.endpoint:}") String endpoint,
                        @Value("${workflow.storage.bucket:}") String name,
                        @Value("${workflow.storage.access-key:}") String access,
                        @Value("${workflow.storage.secret-key:}") String secret,
                        @Value("${workflow.storage.region:us-east-1}") String region,
                        @Value("${workflow.storage.create-bucket:false}") boolean create) {
        if (endpoint.isBlank() && access.isBlank() && secret.isBlank() && !create) {
            return new S3Bucket(null, "", false);
        }
        URI uri;
        try { uri = URI.create(endpoint); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("对象存储地址无效"); }
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !Set.of("", "/").contains(uri.getPath())
                || !"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme())
                    && Set.of("127.0.0.1", "localhost", "[::1]").contains(uri.getHost()))
                || !name.matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]") || access.isBlank() || secret.isBlank()
                || region.isBlank()) {
            throw new IllegalArgumentException("请检查私有桶地址、区域、桶名和凭据。明文 HTTP 仅限本机");
        }
        var http = new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).connectTimeout(3, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS).build();
        var client = MinioClient.builder().endpoint(endpoint).credentials(access, secret)
                .region(region).httpClient(http).build();
        return new S3Bucket(client, name, create);
    }

    private static final class S3Bucket implements ObjectBucket {
        private final MinioClient client;
        private final String name;
        private volatile boolean initialize;

        private S3Bucket(MinioClient client, String name, boolean initialize) {
            this.client = client;
            this.name = name;
            this.initialize = initialize;
        }

        public boolean enabled() { return client != null; }

        public void put(String key, byte[] bytes) {
            try {
                // 仅显式开启的本机开发环境需要建桶权限。生产环境由运维提前创建。
                if (initialize) {
                    if (!client.bucketExists(BucketExistsArgs.builder().bucket(name).build())) {
                        client.makeBucket(MakeBucketArgs.builder().bucket(name).build());
                    }
                    initialize = false;
                }
                client.putObject(PutObjectArgs.builder().bucket(name).object(key)
                        .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                        .contentType("application/octet-stream").build());
            } catch (Exception failed) { throw unavailable(); }
        }

        public byte[] read(String key, int size) {
            if (!enabled()) throw unavailable();
            try (var body = client.getObject(GetObjectArgs.builder().bucket(name).object(key).build())) {
                // 多读一个字节检测对象被替换或长度不符，不接受无限流。
                return body.readNBytes(size + 1);
            } catch (Exception failed) { throw unavailable(); }
        }

        public void remove(String key) {
            if (!enabled()) throw unavailable();
            try {
                client.removeObject(RemoveObjectArgs.builder().bucket(name).object(key).build());
            } catch (Exception failed) { throw unavailable(); }
        }

        private IllegalStateException unavailable() {
            // SDK 的异常可能含头信息或对象路径。
            return new IllegalStateException("对象存储暂不可用");
        }
    }
}
