package com.tutorbridge.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyValidatorTest {

    private final PasswordPolicyValidator validator = new PasswordPolicyValidator();

    @ParameterizedTest
    @ValueSource(strings = {"Secret12", "abcd1234", "TutorBridge2026", "A1b2c3d4e5f6g7h8"})
    void acceptsValidPasswords(String password) {
        assertThat(validator.isValid(password, null)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc1234", "onlyletters", "12345678", "   12345"})
    void rejectsWeakOrMissingPasswords(String password) {
        assertThat(validator.isValid(password, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {73, 100})
    void rejectsPasswordsOver72Characters(int length) {
        String longPassword = "A1" + "a".repeat(length - 2);
        assertThat(validator.isValid(longPassword, null)).isFalse();
    }
}
