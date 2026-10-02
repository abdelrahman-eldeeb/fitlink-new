package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * phase_cc (owner brief 2026-10-02): a client picks one of the FitLink avatars
 * instead of showing their initial. Only the avatar's key is stored, through the
 * existing client-profile PATCH; the artwork ships with the frontend.
 */
class ClientAvatarIT extends IntegrationTestBase {

    private Long userOf(Long client) {
        return jdbc.queryForObject("SELECT user_id FROM client_profiles WHERE id = ?", Long.class, client);
    }

    private String avatarOf(Long client) {
        return jdbc.queryForObject("SELECT avatar_key FROM client_profiles WHERE id = ?", String.class, client);
    }

    @Test
    @DisplayName("A picked avatar is saved and comes back on the client's own profile")
    void pickAndReadBack() {
        Long client = fixtures.client();
        Long userId = userOf(client);
        String token = fixtures.tokenForClient(client);

        var save = patch("/api/users/" + userId + "/client-profile", token,
                "{\"gender\":\"male\",\"avatarKey\":\"a03\"}");
        assertThat(save.status()).as(save.body()).isIn(200, 204);
        assertThat(avatarOf(client)).isEqualTo("a03");

        var read = httpGet("/api/users/" + userId + "/client-profile", token);
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        assertThat(read.body()).contains("\"avatarKey\":\"a03\"");
    }

    @Test
    @DisplayName("A profile save that leaves the avatar out keeps it — older screens can't wipe it")
    void omittedAvatarIsUnchanged() {
        Long client = fixtures.client();
        Long userId = userOf(client);
        String token = fixtures.tokenForClient(client);
        patch("/api/users/" + userId + "/client-profile", token, "{\"gender\":\"male\",\"avatarKey\":\"a07\"}");

        var save = patch("/api/users/" + userId + "/client-profile", token,
                "{\"gender\":\"male\",\"city\":\"Alexandria\"}");
        assertThat(save.status()).as(save.body()).isIn(200, 204);
        assertThat(avatarOf(client)).isEqualTo("a07");
    }

    @Test
    @DisplayName("Anything that is not an avatar key is refused with a message, and nothing changes")
    void badKeyRefused() {
        Long client = fixtures.client();
        Long userId = userOf(client);
        String token = fixtures.tokenForClient(client);
        patch("/api/users/" + userId + "/client-profile", token, "{\"gender\":\"male\",\"avatarKey\":\"a01\"}");

        var bad = patch("/api/users/" + userId + "/client-profile", token,
                "{\"gender\":\"male\",\"avatarKey\":\"https://evil.example/x.png\"}");
        assertThat(bad.status()).as(bad.body()).isEqualTo(400);
        assertThat(bad.body()).contains("Avatar must be one of the FitLink avatars");
        assertThat(avatarOf(client)).isEqualTo("a01");
    }

    @Test
    @DisplayName("One client cannot set another client's avatar")
    void notSomeoneElses() {
        Long victim = fixtures.client();
        Long other = fixtures.client();
        var r = patch("/api/users/" + userOf(victim) + "/client-profile", fixtures.tokenForClient(other),
                "{\"gender\":\"male\",\"avatarKey\":\"a02\"}");
        assertThat(r.status()).as(r.body()).isIn(403, 404);
        assertThat(avatarOf(victim)).isNull();
    }
}
