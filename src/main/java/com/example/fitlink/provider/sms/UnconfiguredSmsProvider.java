package com.example.fitlink.provider.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** No SMS provider is chosen; this says so rather than failing silently. */
public class UnconfiguredSmsProvider implements SmsProvider {

    private static final Logger log = LoggerFactory.getLogger(UnconfiguredSmsProvider.class);

    @Override
    public boolean isConfigured() {
        return false;
    }

    @Override
    public void send(String toPhoneNumber, String message) {
        // No number and no message: a phone number is personal data and this
        // has no reason to put one in a log.
        log.warn("No SMS provider is configured; a message was not sent.");
        throw new SmsDeliveryException("No SMS provider is configured.", null);
    }
}
