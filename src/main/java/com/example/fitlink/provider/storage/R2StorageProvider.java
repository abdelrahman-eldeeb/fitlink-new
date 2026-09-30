package com.example.fitlink.provider.storage;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.time.Duration;

/**
 * Cloudflare R2, through its S3-compatible API.
 *
 * <p>Two buckets, because R2 has no per-object ACL: a bucket is public (served
 * from its r2.dev address or a custom domain) or it is not. So
 * {@link Visibility} picks the bucket rather than an object flag, and a private
 * object cannot be made public by a mistaken header — it is in the wrong
 * bucket to be reachable at all.
 *
 * <p>Public objects get a year of browser caching and {@code immutable}: a key
 * is a fresh UUID per upload and is never overwritten, so a changed picture is
 * a new URL rather than a stale cache.
 *
 * <p>Built by {@code R2StorageConfig} only when the credentials are present.
 */
public class R2StorageProvider implements StorageProvider {

    private static final String PUBLIC_CACHE = "public, max-age=31536000, immutable";
    private static final String PRIVATE_CACHE = "private, no-store";

    private final S3Client client;
    private final S3Presigner presigner;
    private final String publicBucket;
    private final String privateBucket;
    private final String publicBaseUrl;

    public R2StorageProvider(S3Client client, S3Presigner presigner,
                             String publicBucket, String privateBucket, String publicBaseUrl) {
        this.client = client;
        this.presigner = presigner;
        this.publicBucket = publicBucket;
        this.privateBucket = privateBucket;
        this.publicBaseUrl = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                : publicBaseUrl;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public void put(String storageKey, String contentType, byte[] content, Visibility visibility) {
        try {
            client.putObject(PutObjectRequest.builder()
                            .bucket(bucket(visibility))
                            .key(storageKey)
                            .contentType(contentType)
                            .cacheControl(visibility == Visibility.PUBLIC ? PUBLIC_CACHE : PRIVATE_CACHE)
                            .build(),
                    RequestBody.fromBytes(content));
        } catch (SdkException e) {
            throw new StorageException("Could not store " + storageKey, e);
        }
    }

    @Override
    public String publicUrl(String storageKey) {
        return publicBaseUrl + "/" + storageKey;
    }

    @Override
    public String signedUrl(String storageKey, Duration ttl) {
        try {
            return presigner.presignGetObject(GetObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .getObjectRequest(GetObjectRequest.builder()
                                    .bucket(privateBucket).key(storageKey).build())
                            .build())
                    .url().toString();
        } catch (SdkException e) {
            throw new StorageException("Could not sign " + storageKey, e);
        }
    }

    @Override
    public byte[] get(String storageKey, Visibility visibility) {
        try {
            return client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(bucket(visibility)).key(storageKey).build()).asByteArray();
        } catch (SdkException e) {
            throw new StorageException("Could not read " + storageKey, e);
        }
    }

    @Override
    public void delete(String storageKey, Visibility visibility) {
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket(visibility)).key(storageKey).build());
        } catch (SdkException e) {
            throw new StorageException("Could not delete " + storageKey, e);
        }
    }

    private String bucket(Visibility visibility) {
        return visibility == Visibility.PUBLIC ? publicBucket : privateBucket;
    }
}
