package com.example.fitlink.it.support;

import com.example.fitlink.provider.storage.StorageProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The integration suite's object storage: in memory, never a real bucket.
 *
 * <p>Unlike {@code InMemoryStorageProvider} it reports itself configured, so
 * uploads take the production path end to end — validation, metadata
 * stripping, the {@code files} row, rollback cleanup — and a test can look in
 * {@link Recording#objects} to see what actually landed. URLs use reserved
 * {@code .test} hosts so nothing can resolve them.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestStorage {

    public static final String PUBLIC_BASE = "https://public.storage.test/";
    public static final String PRIVATE_BASE = "https://private.storage.test/";

    @Bean
    Recording testStorageProvider() {
        return new Recording();
    }

    public static class Recording implements StorageProvider {

        public record Stored(String contentType, byte[] content, Visibility visibility) {}

        public final Map<String, Stored> objects = new ConcurrentHashMap<>();

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public void put(String storageKey, String contentType, byte[] content, Visibility visibility) {
            objects.put(storageKey, new Stored(contentType, content, visibility));
        }

        @Override
        public String publicUrl(String storageKey) {
            return PUBLIC_BASE + storageKey;
        }

        @Override
        public String signedUrl(String storageKey, Duration ttl) {
            return PRIVATE_BASE + storageKey + "?X-Amz-Expires=" + ttl.toSeconds();
        }

        @Override
        public byte[] get(String storageKey, Visibility visibility) {
            Stored stored = objects.get(storageKey);
            if (stored == null || stored.visibility() != visibility) {
                throw new StorageException("No object " + storageKey, null);
            }
            return stored.content();
        }

        @Override
        public void delete(String storageKey, Visibility visibility) {
            objects.remove(storageKey);
        }
    }
}
