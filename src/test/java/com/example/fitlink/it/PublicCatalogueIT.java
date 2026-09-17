package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The catalogue reads a signed-out visitor needs, and nothing beside them.
 *
 * <p>Three reads are called before any account exists: {@code GET
 * /api/specialties} (the specialty picker on the client and coach sign-up
 * forms), {@code GET /api/hero-slides} (the welcome slideshow) and {@code GET
 * /api/gyms/directory} (the gym pickers on coach sign-up). The first two had an
 * {@code ANY} rule in RolePolicy but were missing from SecurityConfig, so
 * {@code anyRequest().authenticated()} answered the visitor 401 — and the
 * screens, written to degrade quietly, hid the picker and fell back to
 * gradients without a word. Coach sign-up called {@code /api/gyms/search} the
 * same way; that endpoint returns approval and rejection fields, so rather than
 * open it, sign-up now calls a narrow directory of id, name and city.
 * {@code SecurityConfig.PUBLIC_READS} lists all three, for GET alone.
 *
 * <p><b>Why this has to go over HTTP.</b> The decision is made by the Spring
 * Security filter chain and nowhere else: RoleGuard and OwnershipGuard both pass
 * an anonymous request through, on the understanding that the route rules
 * already decided. {@code FrontendCallSurfaceTest} skips signed-out calls for
 * the same reason, which is how this went unnoticed. Only a real request
 * reaches the layer that answers.
 *
 * <p><b>Why the negative cases matter as much.</b> Opening a path is the kind of
 * change that is easy to make a little too wide — a prefix instead of an exact
 * path, every method instead of GET, a wide response instead of a narrow one.
 * The later tests pin those edges.
 *
 * <p><b>Verified able to fail.</b> Remove the {@code PUBLIC_READS} line from
 * {@code SecurityConfig.securityFilterChain} and the three read tests get 401.
 * Put {@code PUT /api/hero-slides/*} back to {@code GYM} in RolePolicy and
 * {@code heroArtworkIsAdminOnly} gets 200 for the gym manager.
 */
class PublicCatalogueIT extends IntegrationTestBase {

    @Test
    @DisplayName("a signed-out visitor can read the active specialties")
    void specialtiesAreReadableSignedOut() {
        HttpReply reply = send("GET", "/api/specialties", null, null);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).as("a JSON list, empty or not").startsWith("[");
    }

    @Test
    @DisplayName("a signed-out visitor can read the welcome slideshow, every slot")
    void heroSlidesAreReadableSignedOut() {
        HttpReply reply = send("GET", "/api/hero-slides", null, null);

        assertThat(reply.status()).isEqualTo(200);
        // All four slots come back even with no artwork uploaded, which is what
        // lets the screen pick gradients per slot rather than guess.
        assertThat(reply.body()).contains("\"CLIENT_COACH\"", "\"CLIENT_GYM\"", "\"COACH\"", "\"GYM\"");
    }

    @Test
    @DisplayName("a signed-out visitor can list approved gyms — only approved, and only id, name and city")
    void gymDirectoryIsReadableSignedOutAndNarrow() {
        Long approved = fixtures.gym();
        Long pending = fixtures.pendingGym();

        HttpReply reply = send("GET", "/api/gyms/directory", null, null);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body())
                .as("the approved gym is listed")
                .contains("\"id\":" + approved + ",");
        assertThat(reply.body())
                .as("a gym awaiting approval is not")
                .doesNotContain("\"id\":" + pending + ",");
        assertThat(reply.body())
                .as("none of what /api/gyms/search carries beyond a name and a city")
                .doesNotContain("approvalStatus", "pendingRejectionReason", "coverImage",
                        "googleMapsUrl", "averageRating", "autoAssignCoaches");

        assertThat(send("GET", "/api/gyms/directory?search=no-gym-is-called-this", null, null).body())
                .as("the search parameter is honoured").isEqualTo("[]");
    }

    @Test
    @DisplayName("the writes beside them still need a session")
    void writesStayClosed() {
        assertThat(send("PUT", "/api/hero-slides/COACH", null, "{\"image\":null}").status())
                .as("replacing the slideshow artwork").isEqualTo(401);
        assertThat(send("POST", "/api/specialties", null, "{\"name\":\"Anything\"}").status())
                .as("another method on the public path — 401, not the 405 a public path would give")
                .isEqualTo(401);
        assertThat(send("GET", "/api/admin/specialties", null, null).status())
                .as("the admin list, deactivated entries included").isEqualTo(401);
    }

    @Test
    @DisplayName("the neighbouring reads were not opened with them")
    void otherCatalogueReadsStayClosed() {
        assertThat(send("GET", "/api/session-types", null, null).status()).isEqualTo(401);
        assertThat(send("GET", "/api/session-count-options", null, null).status()).isEqualTo(401);
        assertThat(send("GET", "/api/gyms/search", null, null).status())
                .as("the wide gym search stays signed-in only").isEqualTo(401);
        assertThat(send("GET", "/api/specialties/1", null, null).status())
                .as("an exact path, not a prefix").isEqualTo(401);
        assertThat(send("GET", "/api/gyms/directory/1", null, null).status())
                .as("an exact path, not a prefix").isEqualTo(401);
    }

    /**
     * The slideshow is the platform's, and the rule used to say GYM. Over HTTP
     * as well as in RoleGuardTest, because what matters is that the admin
     * screen still works once the gym manager is shut out.
     */
    @Test
    @DisplayName("replacing the welcome artwork is for administrators, not gym managers")
    void heroArtworkIsAdminOnly() {
        String gymManager = fixtures.tokenForGymManager(fixtures.gym());
        String admin = fixtures.adminToken();

        assertThat(send("PUT", "/api/hero-slides/COACH", gymManager, "{\"image\":null}").status())
                .as("a gym manager").isEqualTo(403);
        assertThat(send("PUT", "/api/hero-slides/COACH", admin, "{\"image\":null}").status())
                .as("an administrator, from the admin screen").isEqualTo(200);
    }

    /** One request. A null token sends no Authorization header at all — not an empty or bad one. */
    private HttpReply send(String method, String path, String token, String json) {
        try {
            var builder = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + path))
                    .method(method, json == null
                            ? java.net.http.HttpRequest.BodyPublishers.noBody()
                            : java.net.http.HttpRequest.BodyPublishers.ofString(json));
            if (json != null) {
                builder.header("Content-Type", "application/json");
            }
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            var response = java.net.http.HttpClient.newHttpClient().send(
                    builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpReply(response.statusCode(), response.body());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(method + " " + path + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted calling " + path, e);
        }
    }
}
