package com.pokercafe;

import com.pokercafe.common.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ExceptionHandlerTest {
    record Input(@NotBlank String name) {}

    @RestController
    static class Fixture {
        @PostMapping("/fixture")
        void validate(@Valid @RequestBody Input input) {}
        @GetMapping("/fixture")
        void missing() { throw new ResourceNotFoundException("Item missing"); }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Fixture())
            .setControllerAdvice(new ApiExceptionHandler()).addFilters(new RequestIdFilter()).build();

    @Test
    void mapsInvalidBodyToFieldErrors() throws Exception {
        mvc.perform(post("/fixture").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.name").exists())
                .andExpect(jsonPath("$.requestId").isString());
    }

    @Test
    void mapsMissingResource() throws Exception {
        mvc.perform(get("/fixture")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
