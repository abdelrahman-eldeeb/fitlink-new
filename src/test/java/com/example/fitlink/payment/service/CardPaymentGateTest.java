package com.example.fitlink.payment.service;

import com.example.fitlink.common.exception.ServiceUnavailableException;
import com.example.fitlink.provider.payment.PaymentProvider;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** SA-09 (security audit 2026-10-22): no card sale without a gateway that charges it. */
class CardPaymentGateTest {

    private static CardPaymentGate gate(boolean gatewayConfigured, boolean allowSimulated) {
        PaymentProvider provider = mock(PaymentProvider.class);
        when(provider.isConfigured()).thenReturn(gatewayConfigured);
        CardPaymentGate gate = new CardPaymentGate(provider);
        ReflectionTestUtils.setField(gate, "allowSimulated", allowSimulated);
        return gate;
    }

    @Test
    void productionWithOnlyTheMockRefusesCardSales() {
        assertThatThrownBy(() -> gate(false, false).requireAvailable())
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void developmentSimulationStillWorks() {
        assertThatCode(() -> gate(false, true).requireAvailable()).doesNotThrowAnyException();
    }

    @Test
    void aConfiguredGatewayLetsCardSalesThrough() {
        assertThatCode(() -> gate(true, false).requireAvailable()).doesNotThrowAnyException();
    }
}
