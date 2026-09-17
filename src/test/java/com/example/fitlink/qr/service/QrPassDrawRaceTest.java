package com.example.fitlink.qr.service;

import com.example.fitlink.auth.model.AuthSession;
import com.example.fitlink.common.crypto.TokenCipher;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.qr.model.QrCredential;
import com.example.fitlink.qr.model.QrStatus;
import com.example.fitlink.qr.repository.QrCredentialRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Two draws for the same rotating pass at once.
 *
 * <p>Both find the same live code and both revoke it; the second revoke loses
 * the optimistic lock on {@code QrCredential.version}. Found in the browser on
 * 2026-09-14: My passes drew each refresh twice, and every second draw answered
 * 500. A lost race is a refusal — the other draw has already put a live code on
 * screen — so it answers 409 and mints nothing.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class QrPassDrawRaceTest {

    private static final String KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    @Mock private QrCredentialRepository credentialRepository;
    @Mock private TokenCipher tokenCipher;

    private QrCredentialService service;

    @BeforeEach
    void setUp() {
        QrTokenService tokenService = new QrTokenService(KEY);
        tokenService.init();
        service = new QrCredentialService(credentialRepository, tokenService, tokenCipher);
        ReflectionTestUtils.setField(service, "passTtlSeconds", 30L);
        when(tokenCipher.encrypt(anyString())).thenReturn("encrypted");
        when(credentialRepository.saveAndFlush(any(QrCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static AuthSession device() {
        return AuthSession.builder().id(900L)
                .issuedAt(LocalDateTime.now().minusHours(1))
                .expiresAt(LocalDateTime.now().plusDays(1)).build();
    }

    private static ClientProfile client() {
        return ClientProfile.builder().id(2L).user(User.builder().id(31L).build()).build();
    }

    private static QrCredential liveCode(Long id) {
        return QrCredential.builder().id(id).status(QrStatus.ACTIVE)
                .expiresAt(LocalDateTime.now().plusSeconds(20)).build();
    }

    /** The other draw revoked it first, so this revoke's version is stale. */
    private void revokeLosesTheRace(QrCredential previous) {
        doThrow(new ObjectOptimisticLockingFailureException(QrCredential.class, previous.getId()))
                .when(credentialRepository).saveAndFlush(previous);
    }

    @Test
    @DisplayName("a package pass that loses the race is a conflict, and mints nothing")
    void packagePassLosingTheRaceIsAConflict() {
        ClientPackage pkg = ClientPackage.builder().id(61L).client(client())
                .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED).build();
        QrCredential previous = liveCode(7L);
        when(credentialRepository.findActiveByClientPackageId(61L)).thenReturn(Optional.of(previous));
        revokeLosesTheRace(previous);

        assertThatThrownBy(() -> service.issuePackagePass(pkg, device()))
                .isInstanceOf(ConflictException.class);
        // The failed revoke is the only write: no replacement code was minted.
        verify(credentialRepository, times(1)).saveAndFlush(any(QrCredential.class));
    }

    @Test
    @DisplayName("a membership entry pass that loses the race is a conflict, and mints nothing")
    void membershipPassLosingTheRaceIsAConflict() {
        ClientMembership membership = ClientMembership.builder().id(41L).client(client())
                .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED).build();
        QrCredential previous = liveCode(8L);
        when(credentialRepository.findActiveByClientMembershipId(41L)).thenReturn(Optional.of(previous));
        revokeLosesTheRace(previous);

        assertThatThrownBy(() -> service.issueMembershipEntry(membership, device()))
                .isInstanceOf(ConflictException.class);
        verify(credentialRepository, times(1)).saveAndFlush(any(QrCredential.class));
    }
}
