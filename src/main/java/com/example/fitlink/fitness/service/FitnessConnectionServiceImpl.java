package com.example.fitlink.fitness.service;

import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.fitness.dto.FitnessDtos.ActivityResponse;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.provider.ActivityFitnessProvider;
import com.example.fitlink.fitness.provider.FitnessProvider;
import com.example.fitlink.fitness.provider.ProviderTokens;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Everything about a provider connection that is NOT provider-specific:
 * state issuing and validation, token encryption, persistence, refresh,
 * and the reauth bookkeeping.
 *
 * The provider classes below this are deliberately thin — they know
 * their own endpoints and JSON field names and nothing else. Anything a
 * provider could get subtly wrong in a security-relevant way (forgetting
 * `state`, storing a token in plaintext, letting an expired token
 * through) lives here instead, where it is written once.
 */
@Service
public class FitnessConnectionServiceImpl implements FitnessConnectionService {

    private static final Logger log = LoggerFactory.getLogger(FitnessConnectionServiceImpl.class);

    /**
     * Refresh this far ahead of actual expiry. Without a margin, a token
     * that passes the check and then expires during the request fails
     * the very call it was checked for — a race that shows up as rare,
     * unreproducible 401s.
     */
    private static final int EXPIRY_SKEW_MINUTES = 5;

    private final FitnessConnectionRepository connectionRepository;
    private final UserRepository userRepository;
    private final OAuthStateService oauthStateService;
    private final TokenCipher tokenCipher;

    /** Every provider on the classpath, indexed by type. Spring injects
     *  the list, so a new provider registers itself simply by being a
     *  bean — no switch statement here to forget to update. */
    private final Map<FitnessProviderType, FitnessProvider> providers =
            new EnumMap<>(FitnessProviderType.class);

    public FitnessConnectionServiceImpl(FitnessConnectionRepository connectionRepository,
                                        UserRepository userRepository,
                                        OAuthStateService oauthStateService,
                                        TokenCipher tokenCipher,
                                        List<FitnessProvider> providerBeans) {
        this.connectionRepository = connectionRepository;
        this.userRepository = userRepository;
        this.oauthStateService = oauthStateService;
        this.tokenCipher = tokenCipher;
        providerBeans.forEach(p -> this.providers.put(p.getType(), p));
    }

    // ── Connect ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public String startConnect(Long userId, FitnessProviderType providerType) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
        FitnessProvider provider = require(providerType);

        String state = oauthStateService.issue(user, providerType);
        return provider.buildAuthorizationUrl(state);
    }

    @Override
    @Transactional
    public Long completeConnect(FitnessProviderType providerType, String code, String state) {
        FitnessProvider provider = require(providerType);

        // State FIRST, before the code is spent. It answers "whose flow
        // is this?", and until it has, there is no user to attach
        // anything to — exchanging the code first would mean burning a
        // valid code on a request that turns out to be forged.
        Long userId = oauthStateService.consume(state, providerType);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (code == null || code.isBlank()) {
            // A user who declined consent comes back with ?error=access_denied
            // and no code. Not an error worth alarming them about.
            throw new ConflictException(
                    "The connection was cancelled. You can try again any time.");
        }

        ProviderTokens tokens = provider.exchangeCode(code);
        if (tokens.accessToken() == null || tokens.refreshToken() == null) {
            // Both columns are NOT NULL: a connection without a usable
            // credential is not a connection.
            throw new ConflictException(
                    "Could not complete the connection to " + displayName(providerType) + ".");
        }

        // Reconnecting updates in place rather than inserting — the
        // unique index on (user_id, provider) would reject a second row,
        // and the user's intent is "replace", not "add".
        FitnessConnection connection = connectionRepository
                .findByUserIdAndProvider(user.getId(), providerType)
                .orElseGet(() -> FitnessConnection.builder()
                        .user(user)
                        .provider(providerType)
                        .build());

        connection.setProviderUserId(tokens.providerUserId());
        connection.setAccessTokenEncrypted(tokenCipher.encrypt(tokens.accessToken()));
        connection.setRefreshTokenEncrypted(tokenCipher.encrypt(tokens.refreshToken()));
        connection.setTokenExpiresAt(tokens.expiresAt());
        connection.setScopes(tokens.scopes());
        connection.setConnectedAt(LocalDateTime.now());
        // A successful reconnect clears whatever went wrong before.
        connection.setNeedsReauth(false);
        connection.setLastRefreshErrorAt(null);

        connectionRepository.save(connection);
        return user.getId();
    }

    // ── Read / delete ─────────────────────────────────────────────────────────

    @Override
    @Transactional(readOnly = true)
    public List<ConnectionResponse> listConnections(Long userId) {
        // Every provider is listed, connected or not, so the app renders
        // the full set from one call and does not have to know the list.
        return java.util.Arrays.stream(FitnessProviderType.values())
                .map(type -> {
                    Optional<FitnessConnection> existing =
                            connectionRepository.findByUserIdAndProvider(userId, type);
                    FitnessProvider provider = providers.get(type);
                    boolean available = provider != null && provider.isConfigured();
                    return existing
                            .map(c -> new ConnectionResponse(
                                    type.name(), true,
                                    Boolean.TRUE.equals(c.getNeedsReauth()),
                                    available, c.getConnectedAt(), c.getScopes()))
                            .orElseGet(() -> new ConnectionResponse(
                                    type.name(), false,
                                    false, available, null, null));
                })
                .toList();
    }

    @Override
    @Transactional
    public void disconnect(Long userId, FitnessProviderType provider) {
        // Idempotent on purpose: "disconnect something already gone" is
        // the user's desired end state, not a failure.
        connectionRepository.deleteByUserIdAndProvider(userId, provider);
    }

    @Override
    @Transactional
    public List<ActivityResponse> listActivities(Long userId, FitnessProviderType providerType,
                                                 LocalDate since) {
        FitnessProvider provider = require(providerType);
        if (!(provider instanceof ActivityFitnessProvider activityProvider)) {
            // Health providers report daily aggregates, not discrete workouts.
            // Asking one for runs is a programming error, not a user state.
            throw new ConflictException(
                    displayName(providerType) + " does not report individual workouts.");
        }

        FitnessConnection connection = connectionRepository
                .findByUserIdAndProvider(userId, providerType)
                .orElseThrow(() -> new ConflictException(
                        "Connect " + displayName(providerType) + " to see your runs."));

        // Refreshes if needed, and throws the "please reconnect" conflict when
        // the grant is gone — so a revoked connection reads as reconnect-me
        // rather than as an empty week.
        String accessToken = freshAccessToken(connection);

        return activityProvider.fetchActivities(accessToken, since).stream()
                .sorted(java.util.Comparator.comparing(
                        ActivityFitnessProvider.ProviderActivity::startedAt,
                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .map(a -> new ActivityResponse(
                        a.providerActivityId(), a.name(), a.type(), a.startedAt(),
                        a.movingTimeSeconds(), a.distanceMeters(),
                        a.elevationGainMeters(), a.averageHeartRate()))
                .toList();
    }

    // ── Tokens ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public String freshAccessToken(FitnessConnection connection) {
        if (Boolean.TRUE.equals(connection.getNeedsReauth())) {
            throw new ConflictException(
                    "Your " + displayName(connection.getProvider())
                    + " connection needs to be renewed. Please reconnect it.");
        }

        boolean expiringSoon = connection.getTokenExpiresAt()
                .isBefore(LocalDateTime.now().plusMinutes(EXPIRY_SKEW_MINUTES));
        if (!expiringSoon) {
            return tokenCipher.decrypt(connection.getAccessTokenEncrypted());
        }

        FitnessProvider provider = require(connection.getProvider());
        String refreshToken = tokenCipher.decrypt(connection.getRefreshTokenEncrypted());

        ProviderTokens refreshed;
        try {
            refreshed = provider.refreshTokens(refreshToken);
        } catch (Exception e) {
            /*
             * The user revoked access at the provider, or the refresh
             * token itself expired. Recorded rather than retried: a
             * revoked grant will never succeed, and hammering it just
             * burns rate limit against the provider forever. The flag is
             * what turns this into "reconnect Strava" in the UI instead
             * of an unexplained failure inside some later request.
             */
            log.warn("Token refresh failed for user {} provider {}; marking needs-reauth",
                    connection.getUser().getId(), connection.getProvider());
            connection.setNeedsReauth(true);
            connection.setLastRefreshErrorAt(LocalDateTime.now());
            connectionRepository.save(connection);
            throw new ConflictException(
                    "Your " + displayName(connection.getProvider())
                    + " connection needs to be renewed. Please reconnect it.");
        }

        connection.setAccessTokenEncrypted(tokenCipher.encrypt(refreshed.accessToken()));
        // Only overwrite the refresh token when the provider issued a new
        // one. Some rotate it, some omit it — and writing null here would
        // quietly leave a live connection unable to refresh ever again.
        if (refreshed.refreshToken() != null) {
            connection.setRefreshTokenEncrypted(tokenCipher.encrypt(refreshed.refreshToken()));
        }
        connection.setTokenExpiresAt(refreshed.expiresAt());
        connectionRepository.save(connection);

        return refreshed.accessToken();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private FitnessProvider require(FitnessProviderType type) {
        FitnessProvider provider = providers.get(type);
        if (provider == null) {
            throw new ResourceNotFoundException("Unknown provider: " + type);
        }
        if (!provider.isConfigured()) {
            throw new ConflictException(
                    displayName(type) + " is not available on this server yet.");
        }
        return provider;
    }

    private String displayName(FitnessProviderType type) {
        String n = type.name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }
}
