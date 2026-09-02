package com.example.fitlink.provider.payment;

import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Where the payment gateway calls back.
 *
 * <h2>Two things about this endpoint that are easy to get wrong</h2>
 * <b>It takes {@code byte[]}, not a DTO.</b> The signature is over the bytes
 * the provider sent; letting Jackson parse first and verifying against the
 * re-serialised result means verifying a signature over something the sender
 * never signed. Spring will happily bind a body to a record here and the
 * mistake is invisible.
 *
 * <p><b>It answers 200 to things that were refused.</b> A gateway treats a
 * non-2xx as "try again" and will keep resending, for hours. A callback that
 * was verified and then rejected on its merits — wrong amount, unknown
 * reference — is not a transport failure and resending it will not help, so it
 * is recorded, audited and acknowledged. Only a callback that fails
 * <em>verification</em> gets a 400: that one is not from the provider at all,
 * and there is nothing to acknowledge.
 */
@RestController
@RequiredArgsConstructor
public class PaymentWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookController.class);

    private final PaymentWebhookService webhooks;

    public record WebhookAck(String status, String outcome) {}

    @PostMapping(value = "/api/payments/webhook", consumes = "*/*")
    public ResponseEntity<WebhookAck> receive(@Valid @RequestBody(required = false) byte[] rawBody,
                                              HttpServletRequest request) {
        byte[] body = rawBody == null ? new byte[0] : rawBody;
        try {
            PaymentWebhookService.Result result = webhooks.handle(body, headersOf(request));
            return switch (result) {
                case PaymentWebhookService.Result.Accepted(var outcome) ->
                        ResponseEntity.ok(new WebhookAck("accepted", outcome.name()));
                case PaymentWebhookService.Result.AlreadyHandled ignored ->
                        ResponseEntity.ok(new WebhookAck("accepted", "DUPLICATE"));
            };
        } catch (PaymentProvider.WebhookVerificationException rejected) {
            // Logged at warn with the reason but not the body: an unverified
            // payload is attacker-controlled and does not belong in the log.
            log.warn("Refused a payment webhook: {}", rejected.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new WebhookAck("rejected", "SIGNATURE"));
        }
    }

    private static Map<String, String> headersOf(HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        Collections.list(request.getHeaderNames())
                .forEach(name -> headers.put(name, request.getHeader(name)));
        return headers;
    }
}
