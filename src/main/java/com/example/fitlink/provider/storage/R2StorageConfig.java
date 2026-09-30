package com.example.fitlink.provider.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;

/**
 * Wires {@link R2StorageProvider} when an access key is configured, which makes
 * {@code ProviderDefaults}' in-memory stand-in step down.
 *
 * <p>Settings live in {@code application-local.properties} (development) or
 * the environment (production — {@code ProductionSafetyCheck} refuses to boot
 * without them). The integration tests blank the key so the suite never
 * reaches a real bucket.
 *
 * <p>Two details are R2's, not S3's: the region is the literal {@code auto},
 * and checksums are sent only when an operation requires one — newer SDKs add
 * a CRC header to every upload by default, which S3 understands and
 * S3-compatible stores do not all accept.
 */
@Configuration
@ConditionalOnExpression("!'${fitlink.storage.r2.access-key-id:}'.isBlank()")
public class R2StorageConfig {

    @Bean(destroyMethod = "close")
    S3Client r2Client(@Value("${fitlink.storage.r2.account-id}") String accountId,
                      @Value("${fitlink.storage.r2.access-key-id}") String accessKeyId,
                      @Value("${fitlink.storage.r2.secret-access-key}") String secret) {
        return S3Client.builder()
                .endpointOverride(endpoint(accountId))
                .region(Region.of("auto"))
                .credentialsProvider(credentials(accessKeyId, secret))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(5))
                        .socketTimeout(Duration.ofSeconds(30)))
                .build();
    }

    @Bean(destroyMethod = "close")
    S3Presigner r2Presigner(@Value("${fitlink.storage.r2.account-id}") String accountId,
                            @Value("${fitlink.storage.r2.access-key-id}") String accessKeyId,
                            @Value("${fitlink.storage.r2.secret-access-key}") String secret) {
        return S3Presigner.builder()
                .endpointOverride(endpoint(accountId))
                .region(Region.of("auto"))
                .credentialsProvider(credentials(accessKeyId, secret))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    @Bean
    StorageProvider r2StorageProvider(S3Client r2Client, S3Presigner r2Presigner,
                                      @Value("${fitlink.storage.r2.public-bucket}") String publicBucket,
                                      @Value("${fitlink.storage.r2.private-bucket}") String privateBucket,
                                      @Value("${fitlink.storage.r2.public-base-url}") String publicBaseUrl) {
        return new R2StorageProvider(r2Client, r2Presigner, publicBucket, privateBucket, publicBaseUrl);
    }

    private static URI endpoint(String accountId) {
        return URI.create("https://" + accountId.trim() + ".r2.cloudflarestorage.com");
    }

    private static StaticCredentialsProvider credentials(String accessKeyId, String secret) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(accessKeyId.trim(), secret.trim()));
    }
}
