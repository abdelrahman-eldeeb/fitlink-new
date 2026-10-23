package com.example.fitlink.common.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** SA-06 (security audit 2026-10-22): a body with no declared length used to skip the cap. */
class RequestSizeLimitFilterTest {

    private static RequestSizeLimitFilter filter(long max) {
        RequestSizeLimitFilter f = new RequestSizeLimitFilter();
        ReflectionTestUtils.setField(f, "maxBytes", max);
        return f;
    }

    /** A request whose body arrived chunked: Content-Length unknown. */
    private static MockHttpServletRequest chunked(int bytes) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/register/client") {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setContent(new byte[bytes]);
        return request;
    }

    private static final FilterChain READS_EVERYTHING = (req, res) -> {
        try (var in = req.getInputStream()) {
            in.readAllBytes();
        }
    };

    @Test
    void chunkedBodyOverTheCapIsRefused() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter(1024).doFilter(chunked(4096), response, READS_EVERYTHING);
        assertThat(response.getStatus()).isEqualTo(413);
    }

    @Test
    void chunkedBodyUnderTheCapIsUntouched() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        int[] seen = new int[1];
        filter(1024).doFilter(chunked(1000), response,
                (req, res) -> seen[0] = req.getInputStream().readAllBytes().length);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen[0]).isEqualTo(1000);
    }

    @Test
    void declaredOversizeIsStillRefusedUpFront() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.setContent(new byte[2048]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] reached = new boolean[1];
        filter(1024).doFilter(request, response, (req, res) -> reached[0] = true);
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(reached[0]).isFalse();
    }
}
