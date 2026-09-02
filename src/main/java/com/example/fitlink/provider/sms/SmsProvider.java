package com.example.fitlink.provider.sms;

/**
 * Sending one SMS.
 *
 * <p><b>This has no consumer.</b> It is here because the brief asked for the
 * seam and because the alternative — adding it when the first consumer appears
 * — is how a vendor SDK ends up imported into a service class under time
 * pressure. Nothing calls it today, and nothing should be written to call it
 * until there is a reason.
 *
 * <p>Egyptian numbers are the only ones this product serves, but no validation
 * lives here: what a valid number is belongs to whoever sends, and a rule
 * guessed at this layer would be wrong for the first provider that disagreed.
 */
public interface SmsProvider {

    boolean isConfigured();

    /**
     * @param toPhoneNumber in E.164 (+20…), which is what every provider
     *                      accepts and what the database stores
     * @param message       plain text
     * @throws SmsDeliveryException when the send failed
     */
    void send(String toPhoneNumber, String message);

    class SmsDeliveryException extends RuntimeException {
        public SmsDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
