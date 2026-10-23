package com.example.fitlink.user.service;

import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Period;
import java.util.regex.Pattern;

/**
 * The registration rules every signup path shares, regardless of role.
 *
 * This lives outside AuthServiceImpl because gym-manager signup runs through
 * GymServiceImpl instead, and previously enforced a weaker, hand-rolled subset
 * (email uniqueness + an 8-character password) — so gym managers could register
 * with passwords and phone numbers that would have been rejected for a client
 * or a coach. Both callers now go through here.
 */
@Component
@RequiredArgsConstructor
public class RegistrationValidator {

    private final UserRepository userRepository;

    /** An Egyptian mobile number. Public so a request DTO can hold a phone to
     *  the same rule with {@code @Pattern(regexp = PHONE_REGEX)}. */
    public static final String PHONE_REGEX = "^01[0125][0-9]{8}$";
    private static final Pattern PHONE_PATTERN = Pattern.compile(PHONE_REGEX);
    private static final Pattern PASSWORD_PATTERN =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).{9,}$");

    /** The signup password rule on its own, for accounts made without the
     *  rest of a signup — an administrator creating another (SA-13). */
    public static void requireStrongPassword(String password) {
        if (password == null || !PASSWORD_PATTERN.matcher(password).matches())
            throw new ConflictException(
                    "Password must be at least 9 characters and include uppercase, " +
                    "lowercase, a number, and a special character.");
    }

    /** Signup with a password — every pre-existing caller. */
    public void validate(String email, String password,
                         String phone, LocalDate dob, String gender) {
        validate(email, password, phone, dob, gender, true);
    }

    /**
     * @param passwordRequired false only when the account is being created
     *        with a verified Google identity attached, which is then the
     *        credential — see the nullable users.password_hash. A password
     *        supplied anyway is still held to the full rule below, so
     *        "sign up with Google AND set a password" cannot smuggle a
     *        weak one past the policy.
     */
    public void validate(String email, String password,
                         String phone, LocalDate dob, String gender,
                         boolean passwordRequired) {
        if (userRepository.existsByEmail(email))
            throw new ConflictException("An account with this email already exists.");
        boolean passwordOmitted = password == null || password.isBlank();
        if (passwordRequired || !passwordOmitted) {
            if (password == null || !PASSWORD_PATTERN.matcher(password).matches())
                throw new ConflictException(
                        "Password must be at least 9 characters and include uppercase, " +
                        "lowercase, a number, and a special character.");
        }
        if (phone == null || !PHONE_PATTERN.matcher(phone).matches())
            throw new ConflictException(
                    "Phone must be a valid Egyptian mobile number (e.g. 01012345678).");
        if (userRepository.existsByPhoneNumber(phone))
            throw new ConflictException("This phone number is already registered.");
        if (dob == null || dob.isAfter(LocalDate.now()))
            throw new BadRequestException("Date of birth is required and cannot be in the future.");
        if (Period.between(dob, LocalDate.now()).getYears() < 16)
            throw new BadRequestException("You must be at least 16 years old to register.");
        if (gender == null || gender.isBlank())
            throw new BadRequestException("Gender is required.");
        if (!gender.trim().equalsIgnoreCase("male") && !gender.trim().equalsIgnoreCase("female"))
            throw new BadRequestException("Gender must be male or female.");
    }

    /**
     * The stored spelling. Validation accepts any case ("MALE", " Female "),
     * but users.gender is CHECKed against lowercase 'male'/'female' — storing
     * the value as sent turned an accepted "MALE" into a 500 at the insert.
     * Call only after {@link #validate}.
     */
    public static String gender(String gender) {
        return gender == null ? null : gender.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
