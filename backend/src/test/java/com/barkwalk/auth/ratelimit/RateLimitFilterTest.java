package com.barkwalk.auth.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.barkwalk.common.Role;
import com.barkwalk.support.SecurityTestSupport;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

    @AfterEach
    void clear() {
        SecurityTestSupport.clear();
    }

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
        assertThat(blocked.getHeader("Retry-After")).isNotBlank();

        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(loginRequest("203.0.113.11", "203.0.113.10"), otherClient, okChain());
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void bookings_limitIsPerUserIndependentOfIp() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        SecurityTestSupport.authenticate(1L, "a@example.com", Role.USER);
        for (int i = 0; i < 20; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(bookingRequest("203.0.113.10"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(bookingRequest("198.51.100.20"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isNotBlank();

        SecurityTestSupport.authenticate(2L, "b@example.com", Role.USER);
        MockHttpServletResponse otherUser = new MockHttpServletResponse();
        filter.doFilter(bookingRequest("203.0.113.10"), otherUser, okChain());
        assertThat(otherUser.getStatus()).isEqualTo(200);
    }

    @Test
    void bookingCheckout_limitIsTenPerMinutePerUser() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        SecurityTestSupport.authenticate(1L, "a@example.com", Role.USER);
        for (int i = 0; i < 10; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(checkoutRequest("/api/bookings/7/checkout"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(checkoutRequest("/api/bookings/7/checkout"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        SecurityTestSupport.authenticate(2L, "b@example.com", Role.USER);
        MockHttpServletResponse otherUser = new MockHttpServletResponse();
        filter.doFilter(checkoutRequest("/api/bookings/7/checkout"), otherUser, okChain());
        assertThat(otherUser.getStatus()).isEqualTo(200);
    }

    @Test
    void webImages_limitIsTwentyPerMinutePerUser() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        SecurityTestSupport.authenticate(1L, "a@example.com", Role.USER);
        for (int i = 0; i < 20; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(getRequest("/api/web-images"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(getRequest("/api/web-images"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        SecurityTestSupport.authenticate(2L, "b@example.com", Role.USER);
        MockHttpServletResponse otherUser = new MockHttpServletResponse();
        filter.doFilter(getRequest("/api/web-images"), otherUser, okChain());
        assertThat(otherUser.getStatus()).isEqualTo(200);
    }

    @Test
    void webImageThumbs_areNotCountedAgainstSearchLimit() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        SecurityTestSupport.authenticate(1L, "a@example.com", Role.USER);
        for (int i = 0; i < 20; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(getRequest("/api/web-images"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse thumb = new MockHttpServletResponse();
        filter.doFilter(getRequest("/api/web-images/thumb"), thumb, okChain());
        assertThat(thumb.getStatus()).isEqualTo(200);
    }

    @Test
    void webImageThumbs_limitIsSixtyPerMinutePerIp() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int i = 0; i < 60; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(getRequest("/api/web-images/thumb"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(getRequest("/api/web-images/thumb"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        MockHttpServletRequest otherIp = getRequest("/api/web-images/thumb");
        otherIp.setRemoteAddr("198.51.100.20");
        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(otherIp, otherClient, okChain());
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void media_limitIsThreeHundredPerMinutePerIp() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        for (int i = 0; i < 300; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(getRequest("/api/media/profiles/1/photo.jpg"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(getRequest("/api/media/profiles/1/photo.jpg"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);

        MockHttpServletRequest otherIp = getRequest("/api/media/profiles/1/photo.jpg");
        otherIp.setRemoteAddr("198.51.100.20");
        MockHttpServletResponse otherClient = new MockHttpServletResponse();
        filter.doFilter(otherIp, otherClient, okChain());
        assertThat(otherClient.getStatus()).isEqualTo(200);
    }

    @Test
    void webImageImport_limitIsTenPerHourPerUser() throws Exception {
        RateLimitFilter filter = new RateLimitFilter();
        SecurityTestSupport.authenticate(1L, "a@example.com", Role.USER);
        for (int i = 0; i < 10; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(checkoutRequest("/api/walks/4/photos/from-web"), response, okChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(checkoutRequest("/api/walks/4/photos/from-web"), blocked, okChain());
        assertThat(blocked.getStatus()).isEqualTo(429);
    }

    private static MockHttpServletRequest loginRequest(String remoteAddr, String spoofedForwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(remoteAddr);
        request.addHeader("X-Forwarded-For", spoofedForwardedFor);
        return request;
    }

    private static MockHttpServletRequest bookingRequest(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/bookings");
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    private static MockHttpServletRequest checkoutRequest(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.10");
        return request;
    }

    private static MockHttpServletRequest getRequest(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr("203.0.113.10");
        return request;
    }

    private static FilterChain okChain() {
        return (request, response) -> ((MockHttpServletResponse) response).setStatus(200);
    }
}
