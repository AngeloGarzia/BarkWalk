package com.barkwalk.dog.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;

public class ValidDogBirthDateValidator implements ConstraintValidator<ValidDogBirthDate, LocalDate> {
    @Override
    public boolean isValid(LocalDate value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        LocalDate today = LocalDate.now();
        return value.isBefore(today) && !value.isBefore(today.minusYears(30));
    }
}
