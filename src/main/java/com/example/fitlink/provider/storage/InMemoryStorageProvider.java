package com.example.fitlink.provider.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The stand-in when R2 is not configured.
 *
 * <p>It keeps bytes in a map, which is exactly as durable as it sounds: a
 * restart loses everything. That is not a defect to fix here — it is what makes
 * it obvious that this is not storage. {@link #isConfigured()} returns false so
 * that any caller which cares can refuse rather than write into a bucket that
 * evaporates.
 *
 * <p>Its real job is to let the seam be exercised: a test, or a future upload
 * path being developed before R2 is provisioned, gets a working
 * {@code StorageProvider} without a network or a credential. Stands down
 * automatically the moment a real one is registered.
 *
 * <p>The signed URL it returns is deliberately not a URL that resolves. Handing
 * back something plausible-looking that silently 404s is worse than handing
 * back something obviously fake.
 */
public class InMemoryStorageProvider implements StorageProvider {

    private static final Logger log = LoggerFactory.getLogger(InMemoryStorageProvider.class);

    private record Stored(String contentType, byte[] content, Visibility visibility) {}

    private final Map<String, Stored> objects = new ConcurrentHashMap<>();

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public void put(String storageKey, String contentType, byte[] content, Visibility visibility) {
        objects.put(storageKey, new Stored(contentType, content, visibility));
        log.debug("In-memory storage kept {} bytes under {} ({})",
                content.length, storageKey, visibility);
    }

    @Override
    public String publicUrl(String storageKey) {
        return "memory://unconfigured-storage/" + storageKey;
    }

    @Override
    public String signedUrl(String storageKey, Duration ttl) {
        return "memory://unconfigured-storage/" + storageKey + "?ttlSeconds=" + ttl.toSeconds();
    }

    @Override
    public byte[] get(String storageKey, Visibility visibility) {
        Stored stored = objects.get(storageKey);
        if (stored == null) {
            throw new StorageException("No object under " + storageKey, null);
        }
        return stored.content();
    }

    @Override
    public void delete(String storageKey, Visibility visibility) {
        objects.remove(storageKey);
    }
}
