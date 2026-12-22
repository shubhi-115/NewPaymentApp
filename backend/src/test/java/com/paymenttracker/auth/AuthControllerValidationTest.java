package com.paymenttracker.auth;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthControllerValidationTest {
    private ValidatorFactory validatorFactory;
    private Validator validator;

    @BeforeEach
    void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterEach
    void tearDown() {
        validatorFactory.close();
    }

    @Test
    void acceptsExactlySevenDigitPfNumber() {
        var request = new AuthController.SignupRequest("1234567", "password123", "MBS");

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void rejectsPfNumbersThatAreNotExactlySevenDigits() {
        var shortNumber = new AuthController.SignupRequest("123456", "password123", "MBS");
        var nonNumeric = new AuthController.SignupRequest("1234A67", "password123", "MBS");

        assertThat(validator.validate(shortNumber)).isNotEmpty();
        assertThat(validator.validate(nonNumeric)).isNotEmpty();
    }
}
