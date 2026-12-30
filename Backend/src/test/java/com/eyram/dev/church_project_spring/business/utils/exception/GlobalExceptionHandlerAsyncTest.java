package com.eyram.dev.church_project_spring.business.utils.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerAsyncTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FailingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void disconnectedStreamIsNotReportedAsServerError(CapturedOutput output) throws Exception {
        mvc.perform(get("/disconnected")).andExpect(content().string(""));

        assertThat(output).doesNotContain("Unhandled exception", "Failure in @ExceptionHandler");
    }

    @Test
    void otherIoFailuresAreStillReported(CapturedOutput output) throws Exception {
        mvc.perform(get("/broken")).andExpect(status().isInternalServerError());

        assertThat(output).contains("Unhandled exception");
    }

    @Test
    void deliberateRefusalKeepsItsStatusAndIsNotAnIncident(CapturedOutput output) throws Exception {
        mvc.perform(get("/refused")).andExpect(status().isTooManyRequests());
        mvc.perform(get("/refused").accept(MediaType.TEXT_EVENT_STREAM)).andExpect(status().isTooManyRequests());

        assertThat(output).doesNotContain("Unhandled exception", "ERROR", "WARN");
    }

    @Test
    void callerMistakesAreNotIncidents(CapturedOutput output) throws Exception {
        mvc.perform(get("/unknown")).andExpect(status().isNotFound());
        mvc.perform(get("/needs-day")).andExpect(status().isBadRequest());

        assertThat(output).doesNotContain("Unhandled exception", "ERROR");
    }

    @RestController
    static class FailingController {
        @GetMapping("/disconnected")
        void disconnected(HttpServletResponse response) throws IOException {
            response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
            throw new AsyncRequestNotUsableException("Response not usable after response errors.");
        }

        @GetMapping("/refused")
        void refused() {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }

        @GetMapping("/unknown")
        void unknown() throws Exception {
            throw new org.springframework.web.servlet.resource.NoResourceFoundException(org.springframework.http.HttpMethod.GET, "unknown", "unknown");
        }

        @GetMapping("/needs-day")
        void needsDay(@org.springframework.web.bind.annotation.RequestParam String day) {
        }

        @GetMapping("/broken")
        void broken() throws IOException {
            throw new IOException("disk failure");
        }
    }
}
