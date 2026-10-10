package com.example.fitlink.fitness.service;

import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.fitness.dto.FitnessDtos.ConnectionResponse;
import com.example.fitlink.fitness.model.FitnessConnection;
import com.example.fitlink.fitness.model.FitnessProviderType;
import com.example.fitlink.fitness.model.RunSource;
import com.example.fitlink.fitness.provider.DevOnlyProvider;
import com.example.fitlink.fitness.provider.FitnessProvider;
import com.example.fitlink.fitness.provider.ProviderTokens;
import com.example.fitlink.fitness.repository.FitnessConnectionRepository;
import com.example.fitlink.fitness.repository.HealthDayRepository;
import com.example.fitlink.fitness.repository.HealthWorkoutRepository;
import com.example.fitlink.fitness.repository.RunRepository;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
 *
 * <p>Runs are not read here. Since phase_cf they are stored by
 * {@link StravaSyncService} and read by {@link RunService}; this class only
 * decides, on disconnect, whether they stay.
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
    private final RunRepository runRepository;
    private final HealthDayRepository healthDayRepository;
    private final HealthWorkoutRepository healthWorkoutRepository;
    private final TransactionTemplate tx;
    private final boolean keepRunsAfterDisconnect;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    /** Every provider on the classpath, indexed by type. Spring injects
     *  the list, so a new provider registers itself simply by being a
     *  bean — no switch statement here to forget to update. Strava may be
     *  absent (disabled, no mock): then it is reported unavailable. */
    private final Map<FitnessProviderType, FitnessProvider> providers =
            new EnumMap<>(FitnessProviderType.class);

    public FitnessConnectionServiceImpl(FitnessConnectionRepository connectionRepository,
                                        UserRepository userRepository,
                                        OAuthStateService oauthStateService,
                                        TokenCipher tokenCipher,
                                        RunRepository runRepository,
                                        HealthDayRepository healthDayRepository,
                                        HealthWorkoutRepository healthWorkoutRepository,
                                        PlatformTransactionManager transactionManager,
                                        List<FitnessProvider> providerBeans,
                                        @Value("${fitlink.fitness.runs.keep-after-disconnect:true}")
                                        boolean keepRunsAfterDisconnect) {
        this.connectionRepository = connectionRepository;
        this.userRepository = userRepository;
        this.oauthStateService = oauthStateService;
        this.tokenCipher = tokenCipher;
        this.runRepository = runRepository;
        this.healthDayRepository = healthDayRepository;
        this.healthWorkoutRepository = healthWorkoutRepository;
        this.tx = new TransactionTemplate(transactionManager);
        this.keepRunsAfterDisconnect = keepRunsAfterDisconnect;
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
    public void completeConnect(FitnessProviderType providerType, String code, String state, Long sessionUserId) {
        FitnessProvider provider = require(providerType);

        // State FIRST, before the code is spent. It answers "whose flow
        // is this?", and until it has, there is no user to attach
        // anything to — exchanging the code first would mean burning a
        // valid code on a request that turns out to be forged.
        Long userId = oauthStateService.consume(state, providerType);
        if (!userId.equals(sessionUserId)) {
            // Someone else's consent link: refused, and the state is spent.
            log.warn("Connect refused: state of user {} completed by user {}", userId, sessionUserId);
            throw new ConflictException("That connection link is not yours. Please connect again.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (code == null || code.isBlank()) {
            // A user who declined consent comes back with ?error=access_denied
            // and no code. Not an error worth alarming them about.
            throw new ConflictException(
                    "The connection was cancelled. You can try again any time.");
        }

        ProviderTokens tokens = provider.exchangeCode(code);
        if (tokens.accessToken() == null || tokens.refreshToken() == null
                || tokens.providerUserId() == null) {
            // Both token columns are NOT NULL, and without the athlete id no
            // webhook could ever be matched to this account.
            throw new ConflictException(
                    "Could not complete the connection to " + displayName(providerType) + ".");
        }

        // One FitLink account per provider account: the athlete's runs and
        // webhooks must have exactly one owner (uq_fitness_connections_provider_user).
        Optional<FitnessConnection> elsewhere = connectionRepository
                .findByProviderAndProviderUserId(providerType, tokens.providerUserId())
                .filter(c -> !c.getUser().getId().equals(user.getId()));
        if (elsewhere.isPresent()) {
            throw new AccountAlreadyLinkedException("This " + displayName(providerType)
                    + " account is already connected to another FitLink account.");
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

        if (connection.getProviderUserId() != null
                && !connection.getProviderUserId().equals(tokens.providerUserId())) {
            // A different athlete than before: the incremental window
            // belonged to the old one, so the next sync imports in full.
            connection.setLastSyncAt(null);
            connection.setLastSyncStatus(null);
            // And the old account's health data goes, with the coaches' view of
            // it: a new account is shared only after a fresh opt-in (security
            // review 2026-10-08, F2).
            healthDayRepository.deleteAllFor(user.getId(), providerType.name());
            healthWorkoutRepository.deleteAllFor(user.getId(), providerType.name());
            connection.setShareWithCoaches(false);
        }
        connection.setProviderUserId(tokens.providerUserId());
        connection.setAccessTokenEncrypted(tokenCipher.encrypt(tokens.accessToken()));
        connection.setRefreshTokenEncrypted(tokenCipher.encrypt(tokens.refreshToken()));
        connection.setTokenExpiresAt(tokens.expiresAt());
        connection.setScopes(tokens.scopes());
        connection.setConnectedAt(LocalDateTime.now());
        // A successful reconnect clears whatever went wrong before.
        connection.setNeedsReauth(false);
        connection.setReauthReason(null);
        connection.setLastRefreshErrorAt(null);
        connection.setLastSyncError(null);

        connectionRepository.save(connection);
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
                    boolean mock = provider instanceof DevOnlyProvider;
                    return existing
                            .map(c -> new ConnectionResponse(
                                    type.name(), true,
                                    Boolean.TRUE.equals(c.getNeedsReauth()),
                                    available, c.getConnectedAt(), c.getScopes(),
                                    c.getLastSyncAt(),
                                    c.getLastSyncStatus() == null ? null : c.getLastSyncStatus().name(),
                                    mock))
                            .orElseGet(() -> new ConnectionResponse(
                                    type.name(), false,
                                    false, available, null, null, null, null, mock));
                })
                .toList();
    }

    /**
     * Not one transaction: the call back to the provider happens outside it,
     * so a slow provider does not hold a database connection, and its failure
     * does not stop the tokens being forgotten.
     */
    @Override
    public void disconnect(Long userId, FitnessProviderType providerType) {
        Optional<FitnessConnection> found = connectionRepository.findByUserIdAndProvider(userId, providerType);
        // Idempotent on purpose: "disconnect something already gone" is
        // the user's desired end state, not a failure.
        if (found.isEmpty()) return;

        FitnessProvider provider = providers.get(providerType);
        if (provider != null && !Boolean.TRUE.equals(found.get().getNeedsReauth())) {
            try {
                provider.revoke(tokenCipher.decrypt(found.get().getAccessTokenEncrypted()));
            } catch (Exception e) {
                log.warn("Could not withdraw {} access for user {}; forgetting the tokens anyway",
                        providerType, userId);
            }
        }
        forget(userId, providerType);
    }

    @Override
    public void revokedAtProvider(Long userId, FitnessProviderType providerType) {
        forget(userId, providerType);
    }

    private void forget(Long userId, FitnessProviderType providerType) {
        tx.executeWithoutResult(s -> {
            connectionRepository.deleteByUserIdAndProvider(userId, providerType);
            if (providerType == FitnessProviderType.STRAVA && !keepRunsAfterDisconnect) {
                // Strava-compliant retention (see application.properties).
                runRepository.deleteAllFromSource(userId, RunSource.valueOf(providerType.name()).name());
            }
            // My Health's data never outlives the grant (owner, 2026-09-26).
            healthDayRepository.deleteAllFor(userId, providerType.name());
            healthWorkoutRepository.deleteAllFor(userId, providerType.name());
        });
    }

    // ── Tokens ────────────────────────────────────────────────────────────────

    /**
     * noRollbackFor: a refused refresh records needsReauth and THEN throws
     * the "please reconnect" conflict. With the default rollback-on-runtime
     * rule that throw undid the record, so a revoked connection was never
     * marked and every later call retried the dead refresh token (found
     * 2026-10-07 while testing My Runs).
     */
    @Override
    @Transactional(noRollbackFor = ConflictException.class)
    public String freshAccessToken(FitnessConnection connection) {
        if (Boolean.TRUE.equals(connection.getNeedsReauth())) throw reconnect(connection);
        if (!expiringSoon(connection.getTokenExpiresAt())) {
            return tokenCipher.decrypt(connection.getAccessTokenEncrypted());
        }

        /*
         * Refresh under the row's lock (phase_cg). WHOOP rotates refresh
         * tokens and kills the old one on use, so two refreshes at once — a
         * scheduled sync and "Refresh" — had the second spend a dead token,
         * be refused, and mark a healthy connection for reconnecting. The
         * locked re-read shows whether someone refreshed while we waited;
         * then their token is used, not refreshed again.
         *
         * The caller's copy decides whether a refresh is due, not the row's:
         * StravaWebhookService forces one (expiry in the past) to test a
         * deauthorisation.
         */
        String seenAccessToken = connection.getAccessTokenEncrypted();
        FitnessConnection row = connectionRepository.findById(connection.getId())
                .orElseThrow(() -> reconnect(connection));
        // refresh, not just a locking query: within one request (open
        // session in view) findById hands back the caller's own cached
        // instance, and a lock without a re-read would leave its old token
        // in place — the second request then spent the dead refresh token.
        entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (Boolean.TRUE.equals(row.getNeedsReauth())) throw reconnect(row);
        boolean refreshedMeanwhile = !row.getAccessTokenEncrypted().equals(seenAccessToken);
        if (refreshedMeanwhile && !expiringSoon(row.getTokenExpiresAt())) {
            copyTokens(row, connection);
            return tokenCipher.decrypt(row.getAccessTokenEncrypted());
        }

        FitnessProvider provider = require(row.getProvider());
        String refreshToken = tokenCipher.decrypt(row.getRefreshTokenEncrypted());

        ProviderTokens refreshed;
        try {
            refreshed = provider.refreshTokens(refreshToken);
        } catch (com.example.fitlink.fitness.provider.ProviderCallException e) {
            if (e.kind() != com.example.fitlink.fitness.provider.ProviderCallException.Kind.UNAUTHORIZED) {
                // An outage or a rate limit: the grant may well be fine, so
                // the connection is left alone and the caller told to retry.
                throw new ConflictException("Could not reach " + displayName(row.getProvider())
                        + ". Please try again.");
            }
            markRefused(row);
            throw reconnect(row);
        } catch (RuntimeException e) {
            /*
             * The user revoked access at the provider, or the refresh
             * token itself expired. Recorded rather than retried: a
             * revoked grant will never succeed, and hammering it just
             * burns rate limit against the provider forever. The flag is
             * what turns this into "reconnect" in the UI instead of an
             * unexplained failure inside some later request.
             */
            markRefused(row);
            throw reconnect(row);
        }

        row.setAccessTokenEncrypted(tokenCipher.encrypt(refreshed.accessToken()));
        // Only overwrite the refresh token when the provider issued a new
        // one. Some rotate it, some omit it — and writing null here would
        // quietly leave a live connection unable to refresh ever again.
        if (refreshed.refreshToken() != null) {
            row.setRefreshTokenEncrypted(tokenCipher.encrypt(refreshed.refreshToken()));
        }
        row.setTokenExpiresAt(refreshed.expiresAt());
        connectionRepository.save(row);
        copyTokens(row, connection);

        return refreshed.accessToken();
    }

    private static boolean expiringSoon(LocalDateTime expiresAt) {
        return expiresAt.isBefore(LocalDateTime.now().plusMinutes(EXPIRY_SKEW_MINUTES));
    }

    /** Keeps the caller's (possibly detached) copy current, so a second call
     *  with it does not take the lock again for a token already refreshed. */
    private static void copyTokens(FitnessConnection from, FitnessConnection to) {
        if (from == to) return;
        to.setAccessTokenEncrypted(from.getAccessTokenEncrypted());
        to.setRefreshTokenEncrypted(from.getRefreshTokenEncrypted());
        to.setTokenExpiresAt(from.getTokenExpiresAt());
    }

    private void markRefused(FitnessConnection connection) {
        log.warn("Token refresh refused for user {} provider {}; marking needs-reauth",
                connection.getUser().getId(), connection.getProvider());
        connection.setNeedsReauth(true);
        connection.setReauthReason(FitnessConnection.ReauthReason.EXPIRED);
        connection.setLastRefreshErrorAt(LocalDateTime.now());
        connectionRepository.save(connection);
    }

    private ConflictException reconnect(FitnessConnection connection) {
        return new ConflictException("Your " + displayName(connection.getProvider())
                + " connection needs to be renewed. Please reconnect it.");
    }

    @Override
    @Transactional
    public void markNeedsReauth(Long connectionId) {
        connectionRepository.findById(connectionId).ifPresent(c -> {
            c.setNeedsReauth(true);
            // A data call refused with a token we believed live: access was
            // withdrawn at the provider, not merely expired.
            c.setReauthReason(FitnessConnection.ReauthReason.REVOKED);
            c.setLastRefreshErrorAt(LocalDateTime.now());
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private FitnessProvider require(FitnessProviderType type) {
        FitnessProvider provider = providers.get(type);
        if (provider == null || !provider.isConfigured()) {
            throw new ConflictException(
                    displayName(type) + " is not available on this server yet.");
        }
        return provider;
    }

    private String displayName(FitnessProviderType type) {
        if (type == FitnessProviderType.WHOOP) return "WHOOP";
        String n = type.name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }
}
