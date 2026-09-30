package com.example.fitlink.provider.storage;

import com.example.fitlink.provider.storage.StorageProvider.Visibility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

/**
 * Against the real dev buckets — the only test that proves the R2 wiring
 * (endpoint, region, checksum settings, presigning, the public r2.dev URL)
 * rather than the application's use of it.
 *
 * <p>Opt-in, so neither CI nor an everyday {@code ./mvnw test} touches the
 * network: {@code ./mvnw test -Dtest=R2StorageProviderLiveTest -Dr2.live=true}.
 * Reads the keys from {@code application-local.properties}; skips without them.
 * Leaves nothing behind.
 */
@EnabledIfSystemProperty(named = "r2.live", matches = "true")
class R2StorageProviderLiveTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Test
    @DisplayName("public: stored, served at its public URL with its type; private: signed URL only; both deleted")
    void roundTrip() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application-local.properties")) {
            assumeThat(in).as("application-local.properties").isNotNull();
            p.load(in);
        }
        String key = p.getProperty("fitlink.storage.r2.access-key-id", "");
        assumeThat(key).as("R2 access key").isNotBlank();

        R2StorageConfig config = new R2StorageConfig();
        String account = p.getProperty("fitlink.storage.r2.account-id");
        String secret = p.getProperty("fitlink.storage.r2.secret-access-key");
        var client = config.r2Client(account, key, secret);
        var presigner = config.r2Presigner(account, key, secret);
        StorageProvider r2 = config.r2StorageProvider(client, presigner,
                p.getProperty("fitlink.storage.r2.public-bucket"),
                p.getProperty("fitlink.storage.r2.private-bucket"),
                p.getProperty("fitlink.storage.r2.public-base-url"));

        String publicKey = "live-check-" + UUID.randomUUID() + ".png";
        String privateKey = "live-check-" + UUID.randomUUID() + ".pdf";
        byte[] body = "fitlink live check".getBytes(StandardCharsets.US_ASCII);
        try {
            r2.put(publicKey, "image/png", body, Visibility.PUBLIC);
            r2.put(privateKey, "application/pdf", body, Visibility.PRIVATE);

            HttpResponse<byte[]> pub = get(r2.publicUrl(publicKey));
            assertThat(pub.statusCode()).isEqualTo(200);
            assertThat(pub.body()).isEqualTo(body);
            assertThat(pub.headers().firstValue("content-type")).hasValue("image/png");
            assertThat(pub.headers().firstValue("cache-control").orElse("")).contains("immutable");

            HttpResponse<byte[]> signed = get(r2.signedUrl(privateKey, Duration.ofMinutes(2)));
            assertThat(signed.statusCode()).isEqualTo(200);
            assertThat(signed.body()).isEqualTo(body);

            // Not in the public bucket, and unreachable unsigned.
            assertThat(get(r2.publicUrl(privateKey)).statusCode()).isEqualTo(404);
            String unsigned = "https://" + account + ".r2.cloudflarestorage.com/"
                    + p.getProperty("fitlink.storage.r2.private-bucket") + "/" + privateKey;
            assertThat(get(unsigned).statusCode()).isIn(400, 401, 403);

            assertThat(r2.get(privateKey, Visibility.PRIVATE)).isEqualTo(body);
        } finally {
            r2.delete(publicKey, Visibility.PUBLIC);
            r2.delete(privateKey, Visibility.PRIVATE);
            client.close();
            presigner.close();
        }
        assertThat(get(r2.publicUrl(publicKey)).statusCode()).isEqualTo(404);
    }

    private static HttpResponse<byte[]> get(String url) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }
}
