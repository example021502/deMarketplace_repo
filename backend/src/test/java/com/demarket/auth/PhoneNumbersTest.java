package com.demarket.auth;

import com.demarket.common.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumbersTest {

    @Test
    void localNumbersGetTheCountryDialCode() {
        assertThat(PhoneNumbers.normalize("0771234567", "+263")).isEqualTo("+263771234567");
        assertThat(PhoneNumbers.normalize("077 123-4567", "+263")).isEqualTo("+263771234567");
    }

    @Test
    void internationalFormatsAreKept() {
        assertThat(PhoneNumbers.normalize("+263771234567", "+263")).isEqualTo("+263771234567");
        assertThat(PhoneNumbers.normalize("00263771234567", "+263")).isEqualTo("+263771234567");
        assertThat(PhoneNumbers.normalize("263771234567", "+263")).isEqualTo("+263771234567");
    }

    @Test
    void invalidNumbersAreRejected() {
        assertThatThrownBy(() -> PhoneNumbers.normalize("12", "+263")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PhoneNumbers.normalize("abc", "+263")).isInstanceOf(ApiException.class);
    }

    @Test
    void blankInputMeansNoNumber() {
        assertThat(PhoneNumbers.normalize(null, "+263")).isNull();
        assertThat(PhoneNumbers.normalize("  ", "+263")).isNull();
    }

    @Test
    void identifiesEmails() {
        assertThat(PhoneNumbers.looksLikeEmail("a@b.co")).isTrue();
        assertThat(PhoneNumbers.looksLikeEmail("0771234567")).isFalse();
    }
}
