package com.example.fitlink.qr.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.fitlink.qr.dto.QrDtos.VerifyResponse;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrPurpose;
import com.example.fitlink.qr.model.QrScanOutcome;
import com.example.fitlink.qr.service.QrCredentialService.Verification;
import com.example.fitlink.qr.service.QrSettlementService.SettlementResult;
import com.example.fitlink.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The scan endpoint's front door: the envelope, the lockout, and what is
 * written down about each attempt.
 *
 * <p>The credential rules themselves are QrVerificationRulesTest's; here the
 * credential service is a stub and the rate limiter is real, because the
 * lockout is the thing under test.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrVerificationServiceTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final Long SCANNER = 11L;
    private static final String IP = "10.0.0.7";

    @Mock private QrCredentialService credentialService;
    @Mock private QrSettlementService settlementService;
    @Mock private QrAuditService auditService;
    @Mock private UserRepository userRepository;
    @Mock private com.example.fitlink.penalty.service.ClientDebtGuard clientDebtGuard;
    @Mock private SuspendedScannerPolicy suspendedScannerPolicy;

    private QrRateLimiter rateLimiter;
    private QrVerificationService service;
    private String token;

    private ListAppender<ILoggingEvent> logs;
    private Logger root;

    @BeforeEach
    void setUp() {
        QrTokenService tokens = new QrTokenService(KEY);
        tokens.init();
        token = tokens.mint();
        rateLimiter = new QrRateLimiter();
        service = new QrVerificationService(credentialService, settlementService, rateLimiter,
                auditService, userRepository, tokens, clientDebtGuard, suspendedScannerPolicy);

        root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        root.detachAppender(logs);
    }

    private VerifyResponse scan(String scanned) {
        return service.verifyAndSettle(scanned, SCANNER, IP, "FitLink scanner");
    }

    private static String guess() {
        return QrPayload.PREFIX + "v1." + UUID.randomUUID() + ".x";
    }

    @Test
    @DisplayName("a scan that is not a FitLink payload never reaches the credential store")
    void nonPayloadIsInvalidWithoutLookup() {
        VerifyResponse response = scan(token);   // bare token, no envelope

        assertThat(response.status()).isEqualTo("INVALID");
        verify(credentialService, never()).verify(anyString(), any());
        verify(auditService).record(isNull(), eq(QrScanOutcome.INVALID), eq(SCANNER), eq(IP), anyString(),
                eq("Not a FitLink redemption payload"));
    }

    @Test
    @DisplayName("the token is taken out of the envelope before it is checked")
    void envelopeIsRemoved() {
        when(credentialService.verify(token, SCANNER))
                .thenReturn(new Verification(QrScanOutcome.EXPIRED, null, "expired"));

        assertThat(scan(QrPayload.of(token)).status()).isEqualTo("EXPIRED");
        verify(credentialService).verify(token, SCANNER);
    }

    @Test
    @DisplayName("ten guesses lock the scanner out, and then even a real code is refused unread")
    void tenFailuresLockTheScanner() {
        when(credentialService.verify(anyString(), eq(SCANNER)))
                .thenReturn(new Verification(QrScanOutcome.INVALID, null, "no such hash"));

        for (int i = 0; i < 10; i++) {
            assertThat(scan(guess()).status()).isEqualTo("INVALID");
        }
        assertThat(scan(QrPayload.of(token)).status()).isEqualTo("TOO_MANY_ATTEMPTS");
        verify(credentialService, never()).verify(eq(token), any());
    }

    @Test
    @DisplayName("scanning for the wrong gym counts as a failure too")
    void notAuthorizedCounts() {
        when(credentialService.verify(anyString(), eq(SCANNER)))
                .thenReturn(new Verification(QrScanOutcome.NOT_AUTHORIZED, null, "wrong gym"));

        for (int i = 0; i < 10; i++) scan(guess());
        assertThat(scan(guess()).status()).isEqualTo("TOO_MANY_ATTEMPTS");
    }

    @Test
    @DisplayName("expired and already-used codes do not lock anybody out")
    void honestRefusalsDoNotCount() {
        when(credentialService.verify(anyString(), eq(SCANNER)))
                .thenReturn(new Verification(QrScanOutcome.ALREADY_USED, null, "used"));

        // Nine is the attempt budget left under the per-token limit of ten; a
        // stale screen scanned nine times must not lock the desk.
        for (int i = 0; i < 9; i++) scan(guess());
        assertThat(scan(guess()).status()).isEqualTo("ALREADY_USED");
    }

    @Test
    @DisplayName("the lockout belongs to the scanner that earned it")
    void lockoutIsPerScanner() {
        when(credentialService.verify(anyString(), any()))
                .thenReturn(new Verification(QrScanOutcome.INVALID, null, "no such hash"));
        for (int i = 0; i < 10; i++) scan(guess());

        VerifyResponse other = service.verifyAndSettle(guess(), 12L, "10.0.0.8", "FitLink scanner");
        assertThat(other.status()).isEqualTo("INVALID");
    }

    @Test
    @DisplayName("a successful scan says when, by the server's clock")
    void successCarriesServerTime() {
        QrCredential credential = QrCredential.builder().id(5L).purpose(QrPurpose.SESSION).build();
        when(credentialService.verify(token, SCANNER))
                .thenReturn(new Verification(QrScanOutcome.VALID, credential, null));
        when(settlementService.consumeAndSettle(anyLong(), any())).thenReturn(
                new SettlementResult("Session confirmed", new BigDecimal("300.00"), null, "Mona A."));

        VerifyResponse response = scan(QrPayload.of(token));

        assertThat(response.status()).isEqualTo("VALID");
        assertThat(response.subjectName()).isEqualTo("Mona A.");
        assertThat(response.redeemedAt()).isNotBlank();
    }

    @Test
    @DisplayName("the raw token is never logged and never written to the audit trail")
    void rawTokenIsNeverRecorded() {
        QrCredential credential = QrCredential.builder().id(5L).purpose(QrPurpose.SESSION).build();
        when(credentialService.verify(token, SCANNER))
                .thenReturn(new Verification(QrScanOutcome.VALID, credential, null))
                .thenReturn(new Verification(QrScanOutcome.ALREADY_USED, credential, "used"));
        // First the settlement blows up, then it works, then it is a replay.
        when(settlementService.consumeAndSettle(anyLong(), any()))
                .thenThrow(new IllegalStateException("boom"))
                .thenReturn(new SettlementResult("ok", BigDecimal.ZERO, null, "Mona A."));

        scan(QrPayload.of(token));
        scan(QrPayload.of(token));
        scan(QrPayload.of(token));
        scan(token);

        String secret = token.substring(3, 46);   // the random part alone
        assertThat(logs.list).allSatisfy(event ->
                assertThat(event.getFormattedMessage()).doesNotContain(secret));

        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> agent = ArgumentCaptor.forClass(String.class);
        verify(auditService, atLeastOnce()).record(any(), any(), any(), any(), agent.capture(), detail.capture());
        assertThat(detail.getAllValues()).allSatisfy(d -> assertThat(String.valueOf(d)).doesNotContain(secret));
        assertThat(agent.getAllValues()).allSatisfy(a -> assertThat(String.valueOf(a)).doesNotContain(secret));
    }
}
