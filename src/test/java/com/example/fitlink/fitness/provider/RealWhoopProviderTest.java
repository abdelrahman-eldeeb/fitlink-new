package com.example.fitlink.fitness.provider;

import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.service.OAuthStateService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * The WHOOP provider against a stubbed HTTP server shaped like WHOOP's
 * documentation (developer.whoop.com): no request leaves the machine. What
 * it proves is that FitLink sends what WHOOP documents and reads what WHOOP
 * documents — not that WHOOP answers so; that needs a real account
 * (WHOOP_ACTIVATION.md).
 */
class RealWhoopProviderTest {

    private static final String API = "https://api.prod.whoop.com/developer";
    private static final String TOKEN = "https://api.prod.whoop.com/oauth/oauth2/token";
    private static final String SCOPES = "offline read:profile read:cycles read:recovery read:sleep read:workout";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private RealWhoopProvider provider(String id, String secret) {
        return new RealWhoopProvider(builder.build(), id, secret, "", SCOPES, API,
                "https://api.prod.whoop.com/oauth/oauth2/auth", TOKEN, "http://localhost:8080");
    }

    @Test
    @DisplayName("is a health provider for WHOOP; blank keys mean 'not available', not a broken redirect")
    void unconfigured() {
        RealWhoopProvider blank = provider("", "");
        assertThat(blank.getType()).isEqualTo(FitnessProviderType.WHOOP);
        assertThat(blank).isInstanceOf(HealthFitnessProvider.class);
        assertThat(blank.isConfigured()).isFalse();
        assertThatThrownBy(() -> blank.buildAuthorizationUrl("state-123456"))
                .isInstanceOf(ConflictException.class).hasMessage("WHOOP is not available on this server yet.");
    }

    @Test
    @DisplayName("consent URL: WHOOP's authorize endpoint, the configured scopes, state, encoded redirect")
    void authorizationUrl() {
        String url = provider("cid", "secret").buildAuthorizationUrl("abc-_12345678");
        assertThat(url).startsWith("https://api.prod.whoop.com/oauth/oauth2/auth?");
        assertThat(url).contains("client_id=cid", "response_type=code", "state=abc-_12345678",
                "redirect_uri=http%3A%2F%2Flocalhost%3A8080%2Fapi%2Ffitness%2Fwhoop%2Fcallback",
                "scope=offline+read%3Aprofile+read%3Acycles+read%3Arecovery+read%3Asleep+read%3Aworkout");
        assertThat(url).doesNotContain("secret");
    }

    @Test
    @DisplayName("code exchange, then the profile read for the WHOOP user id webhooks are keyed by")
    void exchange() {
        server.expect(requestTo(TOKEN)).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=authorization_code")))
                .andRespond(withSuccess("""
                        {"access_token":"at","expires_in":3600,"refresh_token":"rt","scope":"offline read:cycles","token_type":"bearer"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(API + "/v2/user/profile/basic")).andExpect(header("Authorization", "Bearer at"))
                .andRespond(withSuccess("""
                        {"user_id":10129,"email":"jsmith123@whoop.com","first_name":"John","last_name":"Smith"}
                        """, MediaType.APPLICATION_JSON));

        ProviderTokens t = provider("cid", "secret").exchangeCode("the-code");
        assertThat(t.accessToken()).isEqualTo("at");
        assertThat(t.refreshToken()).isEqualTo("rt");
        assertThat(t.providerUserId()).isEqualTo("10129");
        assertThat(t.expiresAt()).isAfter(LocalDateTime.now().plusMinutes(55));
        server.verify();
    }

    @Test
    @DisplayName("a refresh asks for scope=offline; a refused one is UNAUTHORIZED, an outage is not")
    void refresh() {
        server.expect(requestTo(TOKEN))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("grant_type=refresh_token"),
                        org.hamcrest.Matchers.containsString("scope=offline"))))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> provider("cid", "secret").refreshTokens("old"))
                .isInstanceOfSatisfying(ProviderCallException.class,
                        e -> assertThat(e.kind()).isEqualTo(ProviderCallException.Kind.UNAUTHORIZED));
        server.reset();
        server.expect(requestTo(TOKEN)).andRespond(withServerError());
        assertThatThrownBy(() -> provider("cid", "secret").refreshTokens("old"))
                .isInstanceOfSatisfying(ProviderCallException.class,
                        e -> assertThat(e.kind()).isEqualTo(ProviderCallException.Kind.UNAVAILABLE));
    }

    @Test
    @DisplayName("data: every page of each collection (nextToken), limit 25, mapped")
    void paging() {
        server.expect(requestTo(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.startsWith(API + "/v2/cycle?limit=25&start="),
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("nextToken")))))
                .andRespond(withSuccess("""
                        {"records":[{"id":1,"start":"2026-10-01T05:00:00.000Z","end":"2026-10-02T05:00:00.000Z",
                          "score_state":"SCORED","score":{"strain":9.5,"kilojoule":8000,"average_heart_rate":70,"max_heart_rate":150}}],
                         "next_token":"p2"}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/cycle?limit=25&start=")))
                .andExpect(queryParam("nextToken", "p2"))
                .andRespond(withSuccess("""
                        {"records":[{"id":2,"start":"2026-10-02T05:00:00.000Z","end":null,"score_state":"PENDING_SCORE"}],
                         "next_token":null}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(API + "/v2/recovery?")))
                .andRespond(withSuccess("{\"records\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(API + "/v2/activity/sleep?")))
                .andRespond(withSuccess("{\"records\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(API + "/v2/activity/workout?")))
                .andRespond(withSuccess("{\"records\":[]}", MediaType.APPLICATION_JSON));

        ProviderHealth.Batch b = provider("cid", "secret").fetchHealth("at", LocalDateTime.now().minusDays(3));
        assertThat(b.cycles()).extracting(ProviderHealth.Cycle::cycleId).containsExactly("1", "2");
        assertThat(b.cycles().get(0).strain()).isEqualTo(9.5);
        assertThat(b.cycles().get(1).strain()).isNull();
        server.verify();
    }

    @Test
    @DisplayName("401 on data is UNAUTHORIZED (access withdrawn), 429 is RATE_LIMITED — never an empty batch")
    void failures() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(API + "/v2/cycle?")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> provider("cid", "secret").fetchHealth("at", LocalDateTime.now()))
                .isInstanceOfSatisfying(ProviderCallException.class,
                        e -> assertThat(e.kind()).isEqualTo(ProviderCallException.Kind.UNAUTHORIZED));
        server.reset();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(API + "/v2/cycle?")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> provider("cid", "secret").fetchHealth("at", LocalDateTime.now()))
                .isInstanceOfSatisfying(ProviderCallException.class,
                        e -> assertThat(e.kind()).isEqualTo(ProviderCallException.Kind.RATE_LIMITED));
    }

    @Test
    @DisplayName("disconnect revokes at WHOOP: DELETE /v2/user/access with the member's token")
    void revoke() {
        server.expect(requestTo(API + "/v2/user/access")).andExpect(method(HttpMethod.DELETE))
                .andExpect(header("Authorization", "Bearer at")).andRespond(withNoContent());
        provider("cid", "secret").revoke("at");
        server.verify();
    }

    @Test
    @DisplayName("webhooks verify with the client secret")
    void webhookSecret() {
        byte[] body = "{}".getBytes();
        assertThat(provider("cid", "secret").verifyWebhookSignature("1", body, WhoopMapper.sign("secret", "1", body))).isTrue();
        assertThat(provider("cid", "secret").verifyWebhookSignature("1", body, WhoopMapper.sign("nope", "1", body))).isFalse();
    }

    // ── which WHOOP is wired ─────────────────────────────────────────────────

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(RestClient.class, () -> RestClient.builder().build())
            .withBean(OAuthStateService.class, () -> mock(OAuthStateService.class))
            .withPropertyValues("fitlink.fitness.whoop.scopes=" + SCOPES, "fitlink.fitness.whoop.api-base-url=" + API,
                    "fitlink.fitness.whoop.authorization-url=a", "fitlink.fitness.whoop.token-url=t")
            .withUserConfiguration(RealWhoopProvider.class, MockWhoopProvider.class);

    @Test
    @DisplayName("WHOOP_ENABLED=true → the real provider only, even with the mock flag on")
    void enabledIsReal() {
        runner.withPropertyValues("fitlink.fitness.whoop.enabled=true", "fitlink.fitness.whoop.mock-enabled=true")
                .run(ctx -> assertThat(ctx.getBean(HealthFitnessProvider.class)).isInstanceOf(RealWhoopProvider.class));
    }

    @Test
    @DisplayName("disabled + mock flag → the DEV_ONLY mock; neither → no WHOOP bean, context still starts")
    void mockOrNone() {
        runner.withPropertyValues("fitlink.fitness.whoop.mock-enabled=true")
                .run(ctx -> assertThat(ctx.getBean(HealthFitnessProvider.class))
                        .isInstanceOf(MockWhoopProvider.class).isInstanceOf(DevOnlyProvider.class));
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).doesNotHaveBean(HealthFitnessProvider.class);
        });
    }
}
