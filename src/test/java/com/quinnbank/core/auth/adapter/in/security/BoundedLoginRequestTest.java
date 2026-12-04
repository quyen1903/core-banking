package com.quinnbank.core.auth.adapter.in.security;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;

class BoundedLoginRequestTest {
    @Test
    void streamedBodyCannotExceedLimitWithoutAContentLengthHeader() throws Exception {
        var request = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setContent(new byte[BoundedLoginRequest.MAX_BYTES + 1]);
        var bounded = new BoundedLoginRequest(request);
        assertThatThrownBy(() -> bounded.getInputStream().readAllBytes()).isInstanceOf(IOException.class);
    }

    @Test
    void bodyExactlyAtLimitCanBeRead() throws Exception {
        var request = new MockHttpServletRequest();
        request.setContent(new byte[BoundedLoginRequest.MAX_BYTES]);
        assertThat(new BoundedLoginRequest(request).getInputStream().readAllBytes().length)
                .isEqualTo(BoundedLoginRequest.MAX_BYTES);
    }
}
