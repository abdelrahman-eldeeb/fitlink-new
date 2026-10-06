package com.example.fitlink.user.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EgyptianNationalIdTest {

    @Test
    void foldsArabicDigitsSpacesAndDashes() {
        assertThat(EgyptianNationalId.normalize("٢٩٥٠١٠١١٢٣٤٥٦٧")).isEqualTo("29501011234567");
        assertThat(EgyptianNationalId.normalize("۲۹۵۰۱۰۱۱۲۳۴۵۶۷")).isEqualTo("29501011234567");
        assertThat(EgyptianNationalId.normalize("2 950101 12345-67")).isEqualTo("29501011234567");
        assertThat(EgyptianNationalId.normalize(null)).isNull();
    }

    @Test
    void exactlyFourteenDigits() {
        assertThat(EgyptianNationalId.isValid("29501011234567")).isTrue();
        assertThat(EgyptianNationalId.isValid("2950101123456")).isFalse();
        assertThat(EgyptianNationalId.isValid("295010112345678")).isFalse();
        assertThat(EgyptianNationalId.isValid("2950101123456A")).isFalse();
        assertThat(EgyptianNationalId.isValid(EgyptianNationalId.normalize("+2950101123456"))).isFalse();
        assertThat(EgyptianNationalId.isValid("")).isFalse();
        assertThat(EgyptianNationalId.isValid(null)).isFalse();
    }
}
