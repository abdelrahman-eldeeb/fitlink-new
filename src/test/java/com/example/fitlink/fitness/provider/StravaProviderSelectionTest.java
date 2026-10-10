package com.example.fitlink.fitness.provider;

import com.example.fitlink.fitness.service.OAuthStateService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Which Strava is wired is configuration only, and exactly one at most.
 * Plus the mock's own promises the rest of the suite leans on.
 */
class StravaProviderSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(RestClient.class, () -> RestClient.builder().build())
            .withBean(OAuthStateService.class, () -> mock(OAuthStateService.class))
            .withUserConfiguration(RealStravaProvider.class, MockStravaProvider.class);

    @Test
    @DisplayName("STRAVA_ENABLED=true → the real provider only, even with the mock flag on")
    void enabledIsReal() {
        runner.withPropertyValues("fitlink.fitness.strava.enabled=true", "fitlink.fitness.strava.mock-enabled=true")
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(StravaProvider.class);
                    assertThat(ctx.getBean(StravaProvider.class)).isInstanceOf(RealStravaProvider.class);
                });
    }

    @Test
    @DisplayName("disabled + mock flag → the mock")
    void mockWhenAsked() {
        runner.withPropertyValues("fitlink.fitness.strava.enabled=false", "fitlink.fitness.strava.mock-enabled=true")
                .run(ctx -> assertThat(ctx.getBean(StravaProvider.class)).isInstanceOf(MockStravaProvider.class));
    }

    @Test
    @DisplayName("disabled and no mock → no Strava bean at all, and the context still starts")
    void noneByDefault() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).doesNotHaveBean(StravaProvider.class);
        });
    }

    // ── the mock ─────────────────────────────────────────────────────────────

    private MockStravaProvider connectedMock(long userId) {
        OAuthStateService states = mock(OAuthStateService.class);
        when(states.peekUserId("st")).thenReturn(Optional.of(userId));
        return new MockStravaProvider(states, "http://localhost:8080");
    }

    @Test
    @DisplayName("mock consent returns to FitLink's callback; the athlete is stable per account")
    void mockOAuth() {
        MockStravaProvider m = connectedMock(7);
        String url = m.buildAuthorizationUrl("st");
        assertThat(url).startsWith("http://localhost:8080/api/fitness/strava/callback?code=mock.900000007.");
        String code = url.substring(url.indexOf("code=") + 5, url.indexOf("&state"));
        ProviderTokens t = m.exchangeCode(code);
        assertThat(t.providerUserId()).isEqualTo("900000007");
        assertThat(m.exchangeCode(code).providerUserId()).isEqualTo("900000007");
    }

    @Test
    @DisplayName("mock list omits calories/description like Strava's; the single read has them; a ride is included for the sync to skip")
    void mockData() {
        MockStravaProvider m = connectedMock(7);
        ProviderTokens t = m.exchangeCode("mock.900000007.x");
        List<ActivityFitnessProvider.ProviderActivity> list = m.fetchActivities(t.accessToken(), LocalDate.now().minusDays(365));
        assertThat(list).hasSize(7).anyMatch(a -> a.type().equals("Ride"));
        assertThat(list).allMatch(a -> a.calories() == null && a.description() == null);
        assertThat(m.fetchActivity(t.accessToken(), list.get(0).providerActivityId()).orElseThrow().calories()).isNotNull();
    }

    @Test
    @DisplayName("mock revoke: data calls are refused and refresh fails, as after revoking on strava.com")
    void mockRevoke() {
        MockStravaProvider m = connectedMock(7);
        ProviderTokens t = m.exchangeCode("mock.900000007.x");
        m.revokeAthlete("900000007");
        assertThatThrownBy(() -> m.fetchActivities(t.accessToken(), LocalDate.now()))
                .isInstanceOf(ProviderCallException.class);
        assertThatThrownBy(() -> m.refreshTokens(t.refreshToken())).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("polyline encoding matches Google's reference example")
    void polyline() {
        assertThat(MockStravaProvider.Polyline.encode(new double[][]{
                {38.5, -120.2}, {40.7, -120.95}, {43.252, -126.453}}))
                .isEqualTo("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
    }
}
