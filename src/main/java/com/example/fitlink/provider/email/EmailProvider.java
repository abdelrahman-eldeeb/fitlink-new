package com.example.fitlink.provider.email;

/**
 * Sending one email.
 *
 * <p>No provider is chosen. The interface exists ahead of that choice because
 * it has a consumer waiting: {@code PasswordResetDelivery}, and therefore
 * password reset, which does not work in production and will not until
 * something here can actually send (HANDOFF §6d).
 *
 * <p>Deliberately narrow. No templates, no attachments, no bulk send, no
 * scheduling — every one of those is a guess about a provider nobody has
 * picked, and a guess in an interface is worse than an absence because the
 * first real implementation has to satisfy it.
 */
public interface EmailProvider {

    /**
     * Whether this deployment can actually send.
     *
     * <p>Asked before anything irreversible. Password reset mints no token
     * when the answer is false, because a token nobody can receive still
     * invalidates the user's previous link.
     */
    boolean isConfigured();

    /**
     * @param to      recipient address
     * @param subject plain text
     * @param body    plain text. Not HTML: an interface that accepts HTML has
     *                to say who escapes what, and nothing here needs it yet.
     * @throws EmailDeliveryException when the send failed and the caller must
     *         not pretend otherwise
     */
    void send(String to, String subject, String body);

    /** A send that did not happen. Checked-ness deliberately not imposed: the
     *  callers that must react already do, and the ones that cannot do
     *  anything useful should not be forced to write an empty catch. */
    class EmailDeliveryException extends RuntimeException {
        public EmailDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
