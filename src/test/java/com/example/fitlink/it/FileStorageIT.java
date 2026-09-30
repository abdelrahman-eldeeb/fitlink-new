package com.example.fitlink.it;

import com.example.fitlink.file.model.FilePurpose;
import com.example.fitlink.file.service.FileStorageService;
import com.example.fitlink.file.service.InlineFileMigrator;
import com.example.fitlink.file.service.RejectedCertificateSweeper;
import com.example.fitlink.file.service.TestImages;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.it.support.TestStorage;
import com.example.fitlink.provider.storage.StorageProvider.Visibility;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static com.example.fitlink.file.service.TestImages.SECRET;
import static com.example.fitlink.file.service.TestImages.dataUrl;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Object storage (phase_bz): uploads land in R2 — here the recording
 * {@link TestStorage} — with a {@code files} row, private files come back as
 * short-lived signed URLs and public ones as permanent URLs, photo metadata is
 * stripped, removal removes the object (except where the record needs it), a
 * rolled-back request leaves nothing behind, and the one-time copy of pre-R2
 * inline files is idempotent.
 */
class FileStorageIT extends IntegrationTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PDF = dataUrl("application/pdf", TestImages.pdf());
    private static final String PNG = dataUrl("image/png", TestImages.pngWithMetadata());

    @Autowired private TestStorage.Recording storage;
    @Autowired private FileStorageService files;
    @Autowired private InlineFileMigrator migrator;
    @Autowired private RejectedCertificateSweeper sweeper;

    @BeforeEach
    void emptyBucket() {
        storage.objects.clear();
    }

    private static JsonNode json(HttpReply reply) {
        try {
            return JSON.readTree(reply.body());
        } catch (Exception e) {
            throw new AssertionError("not JSON: " + reply.body(), e);
        }
    }

    private static String keyOf(String url, String base) {
        String rest = url.substring(base.length());
        int q = rest.indexOf('?');
        return q < 0 ? rest : rest.substring(0, q);
    }

    private Map<String, Object> fileRow(String key) {
        return jdbc.queryForMap("SELECT * FROM files WHERE id = CAST(? AS uuid)",
                key.substring(0, key.indexOf('.')));
    }

    private Long userOfCoach(Long coach) {
        return jdbc.queryForObject("SELECT user_id FROM coach_profiles WHERE id = ?", Long.class, coach);
    }

    // ── private files ─────────────────────────────────────────────────────

    @Test
    @DisplayName("a certificate is private: stored in the private bucket, returned as a 15-minute signed URL")
    void certificateIsPrivateAndSigned() {
        Long coach = fixtures.coach();
        HttpReply added = post("/api/coaches/" + coach + "/certifications", fixtures.tokenForCoach(coach), null,
                "{\"title\":\"CPR\",\"pdfData\":\"" + PDF + "\",\"kind\":\"TRAINING\"}");
        assertThat(added.status()).as(added.body()).isEqualTo(201);

        String url = json(added).get("pdfData").asText();
        assertThat(url).startsWith(TestStorage.PRIVATE_BASE).endsWith("?X-Amz-Expires=900");
        assertThat(json(added).get("contentType").asText()).isEqualTo("application/pdf");

        String key = keyOf(url, TestStorage.PRIVATE_BASE);
        assertThat(storage.objects.get(key).visibility()).isEqualTo(Visibility.PRIVATE);
        Map<String, Object> row = fileRow(key);
        assertThat(row.get("purpose")).isEqualTo("COACH_CERTIFICATE");
        assertThat(row.get("visibility")).isEqualTo("PRIVATE");
        assertThat(row.get("owner_user_id")).isEqualTo(userOfCoach(coach));
        assertThat(row.get("uploaded_by_user_id")).isEqualTo(userOfCoach(coach));
        assertThat(jdbc.queryForObject("SELECT pdf_data FROM coach_certifications", String.class)).isNull();
    }

    @Test
    @DisplayName("deleting a certificate keeps its bytes as the record an approval rested on")
    void certificateDeleteKeepsBytes() {
        Long coach = fixtures.coach();
        String token = fixtures.tokenForCoach(coach);
        JsonNode cert = json(post("/api/coaches/" + coach + "/certifications", token, null,
                "{\"title\":\"CPR\",\"pdfData\":\"" + PDF + "\"}"));
        String key = keyOf(cert.get("pdfData").asText(), TestStorage.PRIVATE_BASE);

        assertThat(delete("/api/coaches/" + coach + "/certifications/" + cert.get("id").asLong(), token).status())
                .isEqualTo(204);
        assertThat(storage.objects).containsKey(key);
        Map<String, Object> row = fileRow(key);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("bytes_removed_at")).isNull();
    }

    @Test
    @DisplayName("a health-note PDF is now validated: a real PDF is stored privately, anything else is refused")
    void healthNotePdfValidated() {
        Long client = fixtures.client();
        String token = fixtures.tokenForClient(client);
        String rawPdf = Base64.getEncoder().encodeToString(TestImages.pdf());
        HttpReply ok = post("/api/clients/" + client + "/health/notes", token, null,
                "{\"noteType\":\"MEDICAL\",\"description\":\"lab report\",\"pdfAttachment\":\"" + rawPdf + "\"}");
        assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        assertThat(json(ok).get("pdfAttachment").asText()).startsWith(TestStorage.PRIVATE_BASE);
        assertThat(json(ok).get("pdfStatus").asText()).isEqualTo("PENDING");

        // Before phase_bz this was stored exactly as sent.
        String script = Base64.getEncoder().encodeToString("<script>alert(1)</script>".getBytes());
        HttpReply refused = post("/api/clients/" + client + "/health/notes", token, null,
                "{\"noteType\":\"MEDICAL\",\"description\":\"x\",\"pdfAttachment\":\"" + script + "\"}");
        assertThat(refused.status()).as(refused.body()).isEqualTo(409);
        assertThat(storage.objects).hasSize(1);
    }

    @Test
    @DisplayName("a portfolio photo loses its GPS metadata, keeps its orientation, and is removed with the photo")
    void portfolioPhotoStrippedAndRemoved() {
        Long coach = fixtures.coach();
        String token = fixtures.tokenForCoach(coach);
        HttpReply added = post("/api/coaches/" + coach + "/portfolio", token, null,
                "{\"imageData\":\"" + dataUrl("image/jpeg", TestImages.jpegWithMetadata(6))
                        + "\",\"caption\":null,\"consentConfirmed\":true}");
        assertThat(added.status()).as(added.body()).isEqualTo(201);
        String url = json(added).get("imageData").asText();
        assertThat(url).startsWith(TestStorage.PRIVATE_BASE);

        String key = keyOf(url, TestStorage.PRIVATE_BASE);
        byte[] stored = storage.objects.get(key).content();
        assertThat(TestImages.contains(stored, SECRET)).isFalse();
        assertThat(TestImages.contains(stored, "Exif")).isTrue();       // the orientation-only block
        assertThat(fileRow(key).get("size_bytes")).isEqualTo((long) stored.length);

        assertThat(delete("/api/coaches/" + coach + "/portfolio/" + json(added).get("id").asLong(), token).status())
                .isEqualTo(204);
        assertThat(storage.objects).doesNotContainKey(key);
        assertThat(fileRow(key).get("bytes_removed_at")).isNotNull();
    }

    // ── public files ──────────────────────────────────────────────────────

    @Test
    @DisplayName("a gym cover is public; echoing its URL back changes nothing; a link from elsewhere is refused")
    void gymCoverPublic() {
        Long gym = fixtures.gym();
        String token = fixtures.tokenForGymManager(gym);
        HttpReply set = patch("/api/gyms/" + gym, token, "{\"coverImage\":\"" + PNG + "\"}");
        assertThat(set.status()).as(set.body()).isEqualTo(200);
        String url = json(set).get("coverImage").asText();
        assertThat(url).startsWith(TestStorage.PUBLIC_BASE).endsWith(".png");
        assertThat(storage.objects.get(keyOf(url, TestStorage.PUBLIC_BASE)).visibility())
                .isEqualTo(Visibility.PUBLIC);

        HttpReply echoed = patch("/api/gyms/" + gym, token, "{\"coverImage\":\"" + url + "\"}");
        assertThat(echoed.status()).as(echoed.body()).isEqualTo(200);
        assertThat(json(echoed).get("coverImage").asText()).isEqualTo(url);
        assertThat(storage.objects).hasSize(1);

        HttpReply linked = patch("/api/gyms/" + gym, token, "{\"coverImage\":\"https://example.com/x.png\"}");
        assertThat(linked.status()).as(linked.body()).isEqualTo(400);

        HttpReply notAnImage = patch("/api/gyms/" + gym, token, "{\"coverImage\":\"" + PDF + "\"}");
        assertThat(notAnImage.status()).as(notAnImage.body()).isEqualTo(400);
    }

    // ── failure paths ─────────────────────────────────────────────────────

    @Test
    @DisplayName("an upload inside a transaction that rolls back leaves no object and no row")
    void rollbackRemovesTheObject() {
        assertThatThrownBy(() -> inTransaction(() -> {
            files.store(PNG, FilePurpose.BANNER, null);
            throw new IllegalStateException("something later in the request failed");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(storage.objects).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM files", Long.class)).isZero();
    }

    // ── the one-time copy of pre-R2 inline files ──────────────────────────

    @Test
    @DisplayName("inline files are copied once, keep their inline copy, and a bad one stays inline")
    void inlineFilesMigrated() {
        Long coach = fixtures.coach();
        Long client = fixtures.client();
        jdbc.update("INSERT INTO coach_certifications (coach_profile_id, title, kind, pdf_data, status, uploaded_at) "
                + "VALUES (?, 'Old', 'TRAINING', ?, 'APPROVED', now())", coach, PDF);
        jdbc.update("INSERT INTO health_notes (client_profile_id, note_type, description, pdf_attachment, "
                + "pdf_status, recorded_at) VALUES (?, 'MEDICAL', 'old', ?, 'PENDING', now())",
                client, Base64.getEncoder().encodeToString(TestImages.pdf()));
        jdbc.update("INSERT INTO hero_slides (slot, image) VALUES ('CLIENT_COACH', ?)", PNG);
        // Not a PNG at all: must stay readable inline, not be lost.
        jdbc.update("INSERT INTO hero_slides (slot, image) VALUES ('COACH', 'data:image/png;base64,AAAA')");

        assertThat(migrator.migrateAll()).isEqualTo(3);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM coach_certifications "
                + "WHERE document_file_id IS NOT NULL AND pdf_data IS NOT NULL", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_notes "
                + "WHERE pdf_file_id IS NOT NULL AND pdf_attachment IS NOT NULL", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT image_file_id IS NULL FROM hero_slides WHERE slot = 'COACH'",
                Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT owner_user_id FROM files WHERE purpose = 'COACH_CERTIFICATE'",
                Long.class)).isEqualTo(userOfCoach(coach));
        assertThat(storage.objects).hasSize(3);

        // Idempotent: nothing left to copy, nothing copied twice.
        assertThat(migrator.migrateAll()).isZero();
        assertThat(storage.objects).hasSize(3);

        // Readers now serve the R2 copy.
        HttpReply reply = httpGet("/api/hero-slides", null);
        assertThat(reply.status()).as(reply.body()).isEqualTo(200);
        Map<String, String> bySlot = new java.util.HashMap<>();
        json(reply).forEach(slide -> bySlot.put(slide.get("slot").asText(), slide.path("image").asText(null)));
        assertThat(bySlot.get("CLIENT_COACH")).startsWith(TestStorage.PUBLIC_BASE);
        assertThat(bySlot.get("COACH")).isEqualTo("data:image/png;base64,AAAA");
    }

    // ── rejected certificates are deleted after 30 days (phase_ca) ────────

    private String certificate(Long coach) {
        HttpReply added = post("/api/coaches/" + coach + "/certifications", fixtures.tokenForCoach(coach), null,
                "{\"title\":\"CPR\",\"pdfData\":\"" + PDF + "\"}");
        assertThat(added.status()).as(added.body()).isEqualTo(201);
        return keyOf(json(added).get("pdfData").asText(), TestStorage.PRIVATE_BASE);
    }

    private static String idOf(String key) {
        return key.substring(0, key.indexOf('.'));
    }

    /** Moves an upload into the past, as a month passing would. */
    private void age(String key, int days) {
        jdbc.update("UPDATE files SET created_at = now() - make_interval(days => ?) WHERE id = CAST(? AS uuid)",
                days, idOf(key));
    }

    @Test
    @DisplayName("admin rejecting a certificate or a coach records when; approving clears it")
    void rejectionIsTimed() {
        Long coach = fixtures.coach();
        String admin = fixtures.adminToken();
        certificate(coach);
        Long certId = jdbc.queryForObject("SELECT id FROM coach_certifications", Long.class);

        assertThat(patch("/api/admin/documents/certification/" + certId + "/review", admin,
                "{\"decision\":\"REJECTED\",\"reason\":\"Blurry\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT rejected_at FROM coach_certifications", Object.class)).isNotNull();
        assertThat(patch("/api/admin/documents/certification/" + certId + "/review", admin,
                "{\"decision\":\"APPROVED\"}").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT rejected_at FROM coach_certifications", Object.class)).isNull();

        assertThat(patch("/api/admin/coaches/" + coach + "/reject", admin, "{\"reason\":\"No\"}").status())
                .isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT rejected_at FROM coach_profiles WHERE id = ?", Object.class, coach))
                .isNotNull();
        assertThat(patch("/api/admin/coaches/" + coach + "/approve", admin, null).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT rejected_at FROM coach_profiles WHERE id = ?", Object.class, coach))
                .isNull();
    }

    @Test
    @DisplayName("a certificate rejected 30+ days ago loses its document; recent, pending and approved ones keep theirs")
    void rejectedCertificatesPurgedAfterThirtyDays() {
        Long rejectedCoach = fixtures.coach();
        Long otherCoach = fixtures.coach();
        String ofRejectedAccount = certificate(rejectedCoach);
        String oldRejectedCert = certificate(otherCoach);
        String recentRejectedCert = certificate(otherCoach);
        String oldPending = certificate(otherCoach);
        for (String key : List.of(ofRejectedAccount, oldRejectedCert, recentRejectedCert, oldPending)) age(key, 40);

        jdbc.update("UPDATE coach_profiles SET approval_status = 'REJECTED', "
                + "rejected_at = now() - interval '31 days' WHERE id = ?", rejectedCoach);
        jdbc.update("UPDATE coach_certifications SET status = 'REJECTED', rejected_at = now() - interval '31 days', "
                + "pdf_data = ? WHERE document_file_id = CAST(? AS uuid)", PDF, idOf(oldRejectedCert));
        jdbc.update("UPDATE coach_certifications SET status = 'REJECTED', rejected_at = now() - interval '10 days' "
                + "WHERE document_file_id = CAST(? AS uuid)", idOf(recentRejectedCert));

        assertThat(sweeper.purge(LocalDateTime.now())).isEqualTo(2);

        assertThat(storage.objects).doesNotContainKeys(ofRejectedAccount, oldRejectedCert)
                .containsKeys(recentRejectedCert, oldPending);
        assertThat(fileRow(oldRejectedCert).get("bytes_removed_at")).isNotNull();
        // The pre-R2 inline copy goes too; the certificate row and its decision stay.
        assertThat(jdbc.queryForObject("SELECT pdf_data FROM coach_certifications "
                + "WHERE document_file_id = CAST(? AS uuid)", String.class, idOf(oldRejectedCert))).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM coach_certifications", Long.class)).isEqualTo(4);

        // The coach's own list shows no link for the deleted one.
        JsonNode mine = json(httpGet("/api/coaches/" + otherCoach + "/certifications",
                fixtures.tokenForCoach(otherCoach)));
        int withDocument = 0;
        for (JsonNode c : mine) if (c.hasNonNull("pdfData")) withDocument++;
        assertThat(withDocument).isEqualTo(2);

        // Nothing left on a second run.
        assertThat(sweeper.purge(LocalDateTime.now())).isZero();
    }

    @Test
    @DisplayName("a rejected coach's newly uploaded certificate gets its own 30 days")
    void freshUploadOfRejectedCoachKept() {
        Long coach = fixtures.coach();
        String fresh = certificate(coach);
        jdbc.update("UPDATE coach_profiles SET approval_status = 'REJECTED', "
                + "rejected_at = now() - interval '60 days' WHERE id = ?", coach);

        assertThat(sweeper.purge(LocalDateTime.now())).isZero();
        assertThat(storage.objects).containsKey(fresh);
    }
}
