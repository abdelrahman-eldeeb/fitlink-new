package com.example.fitlink.it;

import com.example.fitlink.it.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Gender at sign-up. Validation accepts any case, but users.gender is CHECKed
 * against lowercase 'male'/'female' — an accepted "MALE" used to reach the
 * insert as sent and fail there as a 500. It is now stored lowercase, and a
 * value that is neither is a 400 before anything is written.
 */
class RegistrationGenderIT extends IntegrationTestBase {

    private static final AtomicInteger N = new AtomicInteger();

    private static String genderField(String gender) {
        return gender == null ? "" : ",\"gender\":\"" + gender + "\"";
    }

    private HttpReply client(String email, String gender) {
        int n = N.incrementAndGet();
        return post("/api/auth/register/client", null, null,
                "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Gender Client\","
                        + "\"phoneNumber\":\"0103" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1995-01-01\""
                        + genderField(gender) + "}");
    }

    private HttpReply gym(String email, String gender) {
        int n = N.incrementAndGet();
        return post("/api/gyms/register", null, null,
                "{\"email\":\"" + email + "\",\"password\":\"Str0ng!Pass\",\"fullName\":\"Gender Manager\","
                        + "\"phoneNumber\":\"0104" + String.format("%07d", n) + "\",\"dateOfBirth\":\"1990-01-01\""
                        + genderField(gender) + ",\"businessName\":\"Gender Gym " + n + "\","
                        + "\"registrationNumber\":\"GEN-" + n + "\",\"buildingNumber\":\"1\",\"streetName\":\"Corniche\","
                        + "\"area\":\"Sidi Gaber\",\"city\":\"Alexandria\",\"governorate\":\"Alexandria\"}");
    }

    private String storedGender(String email) {
        return jdbc.queryForObject("SELECT gender FROM users WHERE email = ?", String.class, email);
    }

    private int accounts(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email);
    }

    @Test
    @DisplayName("any case is accepted and stored lowercase — no 500 at the insert")
    void anyCaseStoredLowercase() {
        HttpReply upper = client("upper@it.test", "MALE");
        assertThat(upper.status()).as(upper.body()).isEqualTo(201);
        assertThat(storedGender("upper@it.test")).isEqualTo("male");

        HttpReply padded = gym("padded@it.test", " Female ");
        assertThat(padded.status()).as(padded.body()).isIn(200, 201);
        assertThat(storedGender("padded@it.test")).isEqualTo("female");
    }

    @Test
    @DisplayName("anything but male/female is a 400 with a clear message, and no account is created")
    void otherValuesRejected() {
        for (String bad : new String[] {"other", "m", "unknown"}) {
            HttpReply c = client("bad-client@it.test", bad);
            assertThat(c.status()).as(bad + " → " + c.body()).isEqualTo(400);
            assertThat(c.body()).contains("Gender must be male or female.");
            HttpReply g = gym("bad-gym@it.test", bad);
            assertThat(g.status()).as(bad + " → " + g.body()).isEqualTo(400);
        }
        HttpReply missing = client("missing@it.test", null);
        assertThat(missing.status()).as(missing.body()).isEqualTo(400);
        assertThat(missing.body()).contains("Gender is required.");

        assertThat(accounts("bad-client@it.test")).isZero();
        assertThat(accounts("bad-gym@it.test")).isZero();
        assertThat(accounts("missing@it.test")).isZero();
    }
}
