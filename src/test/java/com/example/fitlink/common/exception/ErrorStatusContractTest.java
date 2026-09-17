package com.example.fitlink.common.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What each kind of failure answers, as a contract rather than an accident.
 *
 * <p>HANDOFF §0.2a 6 and 7. Forty conditions that meant "your request is
 * malformed" answered <b>409 Conflict</b>, which says the opposite: that the
 * request was fine and the world was not. A caller could not tell "you sent
 * nothing" from "that slot is already taken", so nothing could decide whether
 * retrying unchanged had any hope, and the frontend could not tell the user
 * which had happened.
 *
 * <p>The line drawn, and it is worth keeping when adding to either:
 *
 * <ul>
 *   <li><b>400</b> — decided by the request body alone. It can never succeed as
 *       written.</li>
 *   <li><b>409</b> — needs stored state to know. It would have succeeded a
 *       moment ago, or against different state.</li>
 * </ul>
 *
 * <p>That rule is why "stars must be between 1 and 5" became a 400 while
 * "reversal amount must be between 0 and the amount still owed" stayed a 409:
 * the second one's bound comes from the database.
 */
class ErrorStatusContractTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Nested
    @DisplayName("the four statuses a caller can act on")
    class Statuses {

        @Test
        @DisplayName("a malformed request is 400, not 409")
        void badRequestIs400() {
            ResponseEntity<ErrorResponse> response =
                    handler.handleBadRequest(new BadRequestException("weightKg is required."));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().error()).isEqualTo("BAD_REQUEST");
            assertThat(response.getBody().message())
                    .as("the caller is told what to fix")
                    .isEqualTo("weightKg is required.");
        }

        @Test
        @DisplayName("a state conflict is still 409")
        void conflictIs409() {
            ResponseEntity<ErrorResponse> response =
                    handler.handleConflict(new ConflictException("This slot is already booked."));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        @Test
        @DisplayName("unreadable JSON is the caller's fault, not a 500")
        void unreadableBodyIs400() {
            ResponseEntity<ErrorResponse> response = handler.handleUnreadableBody(
                    new org.springframework.http.converter.HttpMessageNotReadableException(
                            "Unexpected end-of-input", (org.springframework.http.HttpInputMessage) null));

            assertThat(response.getStatusCode())
                    .as("it used to reach the catch-all and be reported as a server fault")
                    .isEqualTo(HttpStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("an unexpected failure is 500 and says nothing about itself")
        void unexpectedIs500AndOpaque() {
            ResponseEntity<ErrorResponse> response =
                    handler.handleUnexpected(new IllegalStateException("connection refused to 10.0.0.4:5432"));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(response.getBody().message())
                    .as("internal detail must not leak to the client")
                    .doesNotContain("10.0.0.4")
                    .isEqualTo("Something went wrong.");
        }
    }

    @Nested
    @DisplayName("bean-validation failures say what to fix, in words")
    class ValidationFailures {

        private org.springframework.web.bind.MethodArgumentNotValidException failureOn(
                List<org.springframework.validation.FieldError> errors) {
            org.springframework.validation.BindingResult binding =
                    new org.springframework.validation.BeanPropertyBindingResult(new Object(), "request");
            errors.forEach(binding::addError);
            return new org.springframework.web.bind.MethodArgumentNotValidException(
                    org.springframework.core.MethodParameter.forExecutable(
                            Object.class.getDeclaredMethods()[0], -1), binding);
        }

        @Test
        @DisplayName("the message is the constraints' own sentences, in field order, with no field names")
        void speaksInSentences() {
            var response = handler.handleValidationFailure(failureOn(List.of(
                    new org.springframework.validation.FieldError("request", "stars",
                            "A rating must be between 1 and 5 stars."),
                    new org.springframework.validation.FieldError("request", "clientProfileId",
                            "A client profile is required."))));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().message())
                    .as("an admin used to read \"discountValue must be greater than 0.0\"")
                    .isEqualTo("A client profile is required. A rating must be between 1 and 5 stars.");
        }

        @Test
        @DisplayName("field ORDER is stable, so the message does not churn between identical requests")
        void fieldOrderIsStable() {
            var a = handler.handleValidationFailure(failureOn(List.of(
                    new org.springframework.validation.FieldError("request", "stars", "bad"),
                    new org.springframework.validation.FieldError("request", "clientProfileId", "bad"))));
            var b = handler.handleValidationFailure(failureOn(List.of(
                    new org.springframework.validation.FieldError("request", "clientProfileId", "bad"),
                    new org.springframework.validation.FieldError("request", "stars", "bad"))));

            assertThat(a.getBody().message()).isEqualTo(b.getBody().message());
        }

        @Test
        @DisplayName("a failure with no field errors still says something useful")
        void emptyFailureStillReads() {
            var response = handler.handleValidationFailure(failureOn(List.of()));

            assertThat(response.getBody().message()).isEqualTo("The request is not valid.");
        }
    }
}
