package com.urbanlens.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ValidationFixture())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void rejectsInvalidFieldsWithoutReturningSubmittedValues() throws Exception {
        var response = mvc.perform(post("/fixture").contentType(MediaType.APPLICATION_JSON_VALUE)
                        .content("""
                                {"name":"submitted-sensitive-value"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.validationErrors[0].field").value("name"))
                .andExpect(jsonPath("$.error.validationErrors[0].code").value("Size"))
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("submitted-sensitive-value");
    }

    @Test
    void retainsBodyFieldNamesWhenBodyAndParametersFailTogether() throws Exception {
        mvc.perform(post("/mixed-fixture").param("limit", "0").contentType(MediaType.APPLICATION_JSON_VALUE)
                        .content("""
                                {"name":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.validationErrors[?(@.field == 'name' && @.code == 'NotBlank')]")
                        .isNotEmpty())
                .andExpect(jsonPath("$.error.validationErrors[?(@.field == 'limit' && @.code == 'Min')]")
                        .isNotEmpty());
    }

    @Test
    void validatesRequestParameters() throws Exception {
        mvc.perform(get("/fixture").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.validationErrors[0].field").value("limit"))
                .andExpect(jsonPath("$.error.validationErrors[0].code").value("Min"));
    }

    @Test
    void distinguishesMalformedJsonAndPreservesFrameworkHeaders() throws Exception {
        mvc.perform(post("/fixture").contentType(MediaType.APPLICATION_JSON_VALUE).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));
        mvc.perform(post("/failure")).andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, "GET"))
                .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void concealsUnexpectedExceptionDetails() throws Exception {
        var response = mvc.perform(get("/failure")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andReturn().getResponse();
        assertThat(response.getContentAsString()).doesNotContain("internal-diagnostic");
    }

    @RestController
    static class ValidationFixture {
        @PostMapping("/fixture")
        void submit(@Valid @RequestBody Input input) {
        }

        @PostMapping("/mixed-fixture")
        void submitWithLimit(@Valid @RequestBody Input input, @RequestParam @Min(1) int limit) {
        }

        @GetMapping("/fixture")
        void list(@RequestParam @Min(1) int limit) {
        }

        @GetMapping("/failure")
        void fail() {
            throw new IllegalStateException("internal-diagnostic");
        }
    }

    record Input(@NotBlank @Size(max = 8) String name) {
    }
}
