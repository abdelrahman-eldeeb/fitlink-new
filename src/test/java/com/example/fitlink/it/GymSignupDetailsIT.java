package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The gym step of gym sign-up (owner brief 2026-10-05, four-step form): name,
 * registration number and address are checked by the server too, not only by
 * the form, and a refusal creates nothing.
 */
class GymSignupDetailsIT extends IntegrationTestBase {

    private static final AtomicInteger N = new AtomicInteger();

    private HttpReply register(String email, String businessJson) {
        int n = N.incrementAndGet();
        return post("/api/gyms/register", null, null,
                "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Details Manager\","
                        + "\"phoneNumber\":\"0105" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1990-01-01\","
                        + "\"gender\":\"female\"," + businessJson + "}");
    }

    private static String business(String name, String reg, String street) {
        return "\"businessName\":" + name + ",\"registrationNumber\":" + reg + ",\"buildingNumber\":\"1\","
                + "\"streetName\":" + street + ",\"area\":\"Sidi Gaber\",\"city\":\"Alexandria\","
                + "\"governorate\":\"Alexandria\"";
    }

    private int accounts(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email);
    }

    @Test
    @DisplayName("a complete gym step registers a pending gym")
    void complete() {
        HttpReply r = register("ok-gym@it.test", business("\"Sea Gym\"", "\"CR-123/45\"", "\"Corniche\""));
        assertThat(r.status()).as(r.body()).isIn(200, 201);
        assertThat(jdbc.queryForObject("SELECT registration_number FROM gyms", String.class)).isEqualTo("CR-123/45");
    }

    @Test
    @DisplayName("missing name, a malformed or taken registration number, or a missing address part is refused")
    void refused() {
        assertThat(register("taken-first@it.test", business("\"First\"", "\"TAKEN-1\"", "\"Corniche\"")).status())
                .isIn(200, 201);

        String[][] bad = {
                {"no-name@it.test", business("\"  \"", "\"REG-1\"", "\"Corniche\""), "400"},
                {"bad-reg@it.test", business("\"Gym\"", "\"no spaces allowed\"", "\"Corniche\""), "400"},
                {"short-reg@it.test", business("\"Gym\"", "\"AB\"", "\"Corniche\""), "400"},
                {"null-reg@it.test", business("\"Gym\"", "null", "\"Corniche\""), "400"},
                {"taken@it.test", business("\"Gym\"", "\"TAKEN-1\"", "\"Corniche\""), "409"},
                {"no-street@it.test", business("\"Gym\"", "\"REG-2\"", "\"\""), "400"},
        };
        for (String[] c : bad) {
            HttpReply r = register(c[0], c[1]);
            assertThat(r.status()).as(c[0] + " → " + r.body()).isEqualTo(Integer.parseInt(c[2]));
            assertThat(accounts(c[0])).as(c[0]).isZero();
        }
    }
}
