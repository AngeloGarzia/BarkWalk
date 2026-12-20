package com.barkwalk.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.barkwalk.auth.ratelimit.RecipientEmailRateLimiter.Kind;
import org.junit.jupiter.api.Test;

class RecipientEmailRateLimiterTest {

    @Test
    void fourthSendOfSameTypeIsRejectedWhileAnotherEmailStillPasses() {
        RecipientEmailRateLimiter limiter = new RecipientEmailRateLimiter();
        assertThat(limiter.tryAcquire("Ada@Example.com", Kind.FORGOT_PASSWORD)).isTrue();
        assertThat(limiter.tryAcquire(" ada@example.com ", Kind.FORGOT_PASSWORD)).isTrue();
        assertThat(limiter.tryAcquire("ada@example.com", Kind.FORGOT_PASSWORD)).isTrue();
        assertThat(limiter.tryAcquire("ada@example.com", Kind.FORGOT_PASSWORD)).isFalse();
        assertThat(limiter.tryAcquire("other@example.com", Kind.FORGOT_PASSWORD)).isTrue();
    }

    @Test
    void dailyCapAppliesAcrossTypes() {
        RecipientEmailRateLimiter limiter = new RecipientEmailRateLimiter();
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("cap@example.com", Kind.FORGOT_PASSWORD)).isTrue();
            assertThat(limiter.tryAcquire("cap@example.com", Kind.RESEND_VERIFICATION)).isTrue();
            assertThat(limiter.tryAcquire("cap@example.com", Kind.EXISTING_ACCOUNT)).isTrue();
        }
        assertThat(limiter.tryAcquire("cap@example.com", Kind.FORGOT_PASSWORD)).isFalse();
    }
}
