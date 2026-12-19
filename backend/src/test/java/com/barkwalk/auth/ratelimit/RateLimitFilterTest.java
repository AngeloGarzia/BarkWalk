package com.barkwalk.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    @Test
    void login_usesRemoteAddrAndIgnoresSpoofedForwardedFor() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        MockHttpServletRequest first = loginRequest("203.0.113.10", "198.51.100.1");
        MockHttpServletResponse firstResponse = new MockHttpServletResponse();
        filter.doFilter(first, firstResponse, okChain());
        assertThat(firstResponse.getStatus()).isEqualTo(200);

        for (int i = 0; i < 19; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(loginRequest("203.0.113.10", "198.51.100." + (i + 2)), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(loginRequest("203.0.113.10", "203.0.113.99"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(loginRequest("203.0.113.11", "203.0.113.10"), otherClient, okChain());
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    private static MockHttpServletRequest loginRequest(String remoteAddr, String spoofedForwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(remoteAddr);
        request.addHeader("X-Forwarded-For", spoofedForwardedFor);
        return request;
    }

    private static FilterChain okChain() {
        return (request, response) -> ((MockHttpServletResponse) response).setStatus(200);
    }
}
