package com.example.fitlink.token.service;

import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.provider.payment.PaymentProvider;
import com.example.fitlink.token.repository.TokenPurchaseRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * No Tokens from a gateway that takes no money (security review 2026-09-25):
 * with the mock provider and {@code fitlink.payments.allow-simulated} off —
 * production's setting — buying Tokens is refused before anything is written
 * or any charge is started.
 */
@ExtendWith(MockitoExtension.class)
class TokenPurchaseGatewayTest {

    @Mock private TokenPurchaseRepository purchases;
    @Mock private TokenSettingsService settings;
    @Mock private TokenWalletService wallet;
    @Mock private PaymentProvider provider;
    @Mock private com.example.fitlink.payment.service.FinancialLedgerService ledger;
    @Mock private com.example.fitlink.common.notification.TokenNotifier tokenNotifier;
    @Mock private com.example.fitlink.user.repository.ClientProfileRepository clientProfiles;
    @Mock private com.example.fitlink.common.audit.AuditLog auditLog;

    @InjectMocks private TokenPurchaseService service;

    @Test
    @DisplayName("an unconfigured gateway with simulation off: 503, nothing written, no charge started")
    void refusedWithoutARealGateway() {
        ReflectionTestUtils.setField(service, "allowSimulated", false);
        when(provider.isConfigured()).thenReturn(false);

        assertThatThrownBy(() -> service.start(1L, 2L))
                .isInstanceOf(ServiceUnavailableException.class);

        verifyNoInteractions(purchases, settings, clientProfiles);
        verify(provider, never()).createPayment(any(), any(), any(), any());
    }
}
