package com.barkwalk.dog.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Constraint(validatedBy = ValidDogBirthDateValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidDogBirthDate {
    String message() default "birthDate must be in the past and at most 30 years ago";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
