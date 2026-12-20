package com.barkwalk.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void illegalArgumentHidesInternalMessage() {
        ProblemDetail problem = handler.handleIllegalArgument(new IllegalArgumentException("secret-detail"));
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getTitle()).isEqualTo("Requête invalide");
        assertThat(problem.getDetail()).isNull();
    }

    @Test
    void validationKeepsInvalidRequestTitle() throws Exception {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "request");
        binding.addError(new FieldError("request", "email", "must not be blank"));
        Method method = Sample.class.getDeclaredMethod("accept", String.class);
        MethodArgumentNotValidException ex =
                new MethodArgumentNotValidException(new MethodParameter(method, 0), binding);

        ProblemDetail problem = handler.handleValidation(ex);

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getTitle()).isEqualTo("Requête invalide");
    }

    @Test
    void genericExceptionHidesInternalMessage() {
        ProblemDetail problem = handler.handleGeneric(new RuntimeException("secret-detail"));
        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getTitle()).isEqualTo("Erreur interne");
        assertThat(problem.getDetail()).isEqualTo("Une erreur interne s'est produite.");
        assertThat(problem.getDetail()).doesNotContain("secret-detail");
    }

    private static final class Sample {
        @SuppressWarnings("unused")
        void accept(String email) {}
    }
}
