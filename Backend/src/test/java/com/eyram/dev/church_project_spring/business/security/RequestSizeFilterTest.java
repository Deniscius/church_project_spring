package com.eyram.dev.church_project_spring.business.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestSizeFilterTest {
    private final RequestSizeFilter filter = new RequestSizeFilter(DataSize.ofBytes(10));

    @Test
    void aHeavyRequestIsRefusedBeforeBeingRead() throws Exception {
        assertThat(send("application/json", 10).getStatus()).isEqualTo(200);
        assertThat(send("application/json", 11).getStatus()).isEqualTo(413);
        assertThat(send(null, 11).getStatus()).isEqualTo(413);
        assertThat(send("Multipart/Form-Data; boundary=x", 11).getStatus()).isEqualTo(200);
    }

    @Test
    void anUnannouncedSizeIsCountedWhileReading() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/webhooks/saspay") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        request.setContent(new byte[11]);
        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> req.getInputStream().readAllBytes())).isInstanceOf(IOException.class);
    }

    private MockHttpServletResponse send(String type, int size) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demandes");
        request.setContentType(type);
        request.setContent(new byte[size]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
