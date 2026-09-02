package com.example.fitlink.provider.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The default: there is no mail server, and it says so.
 *
 * <p>Registered by {@code ProviderDefaults}, which stands it down the moment a
 * real {@code EmailProvider} bean exists — no wiring to remember, no line to
 * comment out, and no window where two providers both think they are in
 * charge.
 *
 * <p>It does not log the message body. A password-reset link in a log file is
 * still a credential in plain text wherever logs are shipped, and "we only
 * logged it" is how that ends up somewhere it should not be — the same
 * reasoning as {@code UnconfiguredPasswordResetDelivery}, which this replaces.
 */
public class UnconfiguredEmailProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(UnconfiguredEmailProvider.class);

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public void send(String to, String subject, String body) {
        // Neither recipient nor body. The subject alone is enough to see that
        // something wanted to send and could not.
        log.warn("No email provider is configured; a message with subject \"{}\" was not sent.",
                subject);
        throw new EmailDeliveryException("No email provider is configured.", null);
    }
}
