package com.ankan.flashsale.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.ankan.flashsale.common.web.CorrelationIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    record Body(@NotBlank String name) {
    }

    @RestController
    static class FailingController {
        @GetMapping("/sold-out")
        void soldOut() {
            throw new ApiException(ErrorCode.SOLD_OUT, "This drop is sold out.");
        }

        @GetMapping("/crash")
        void crash() {
            throw new IllegalStateException("password=hunter2");
        }

        @PostMapping("/validated")
        void validated(@Valid @RequestBody Body body) {
        }
    }

    private final MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders.standaloneSetup(new FailingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .addFilters(new CorrelationIdFilter())
            .build());

    @Test
    void mapsApiExceptionsToTheirCodeAndStatus() {
        var result = mvc.get().uri("/sold-out").header(CorrelationIdFilter.HEADER, "req-1").exchange();

        assertProblem(result, 409, "SOLD_OUT");
        assertThat(result).bodyJson().extractingPath("$.requestId").isEqualTo("req-1");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("This drop is sold out.");
    }

    @Test
    void hidesTheCauseOfUnexpectedErrors() {
        var result = mvc.get().uri("/crash").exchange();

        assertProblem(result, 500, "INTERNAL_ERROR");
        assertThat(result).bodyText().doesNotContain("hunter2");
    }

    @Test
    void listsInvalidFields() {
        var result = post("{\"name\": \"\"}");

        assertProblem(result, 400, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("name");
    }

    @Test
    void addsACodeToSpringsOwnErrors() {
        assertProblem(post("{not json"), 400, "BAD_REQUEST");
        assertProblem(mvc.delete().uri("/sold-out").exchange(), 405, "METHOD_NOT_ALLOWED");
    }

    private MvcTestResult post(String json) {
        return mvc.post().uri("/validated").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private static void assertProblem(MvcTestResult result, int status, String code) {
        assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }
}
