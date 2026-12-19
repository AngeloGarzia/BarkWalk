package com.barkwalk.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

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
    void genericExceptionHidesInternalMessage() {
        ProblemDetail problem = handler.handleGeneric(new RuntimeException("secret-detail"));
        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getTitle()).isEqualTo("Requête invalide");
        assertThat(problem.getDetail()).isNull();
    }
}
