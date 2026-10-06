package com.example.fitlink.user.service;

import java.util.regex.Pattern;

/**
 * The Egyptian national ID number a coach gives at sign-up (owner brief
 * 2026-10-05): exactly 14 digits. Only the shape is checked — the owner asked
 * for no decoding of the century, birth date or governorate packed into it.
 *
 * Phones with an Arabic keyboard type Arabic-Indic digits (٠١٢…), and people
 * copy the number with spaces or dashes between the groups; both are folded
 * to plain ASCII digits before the check, so the stored value is always the
 * same 14 characters however it was typed.
 */
public final class EgyptianNationalId {

    private static final Pattern FOURTEEN_DIGITS = Pattern.compile("^[0-9]{14}$");

    private EgyptianNationalId() {}

    /** Arabic-Indic and Persian digits to ASCII; spaces and dashes dropped.
     *  Anything else is left alone, so it fails {@link #isValid}. Null stays null. */
    public static String normalize(String raw) {
        if (raw == null) return null;
        StringBuilder out = new StringBuilder(raw.length());
        for (char c : raw.toCharArray()) {
            if (c >= '٠' && c <= '٩') out.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') out.append((char) ('0' + (c - '۰')));
            else if (c == ' ' || c == '-' || c == ' ') continue;
            else out.append(c);
        }
        return out.toString();
    }

    public static boolean isValid(String normalized) {
        return normalized != null && FOURTEEN_DIGITS.matcher(normalized).matches();
    }
}
