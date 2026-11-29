package com.demarket.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenHasherTest {

    @Test
    void hmacIsDeterministicAndKeyDependent() {
        String a = TokenHasher.hmacSha256Hex("secret", "payload");
        assertThat(a).isEqualTo(TokenHasher.hmacSha256Hex("secret", "payload")).hasSize(64);
        assertThat(a).isNotEqualTo(TokenHasher.hmacSha256Hex("other", "payload"));
        assertThat(a).isNotEqualTo(TokenHasher.hmacSha256Hex("secret", "payload2"));
    }

    @Test
    void constantTimeEqualsComparesValues() {
        assertThat(TokenHasher.constantTimeEquals("abc", "abc")).isTrue();
        assertThat(TokenHasher.constantTimeEquals("abc", "abd")).isFalse();
        assertThat(TokenHasher.constantTimeEquals("abc", "abcd")).isFalse();
    }

    @Test
    void otpCodesAreNumericWithTheRequestedLength() {
        for (int i = 0; i < 50; i++) assertThat(TokenHasher.randomNumericCode(6)).matches("\\d{6}");
    }

    @Test
    void randomTokensDoNotRepeat() {
        assertThat(TokenHasher.randomToken()).isNotEqualTo(TokenHasher.randomToken());
    }
}
