package com.flashticket.global.exception;

import java.util.NoSuchElementException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestParam;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({GlobalExceptionHandler.class, GlobalExceptionHandlerTest.TestController.class})
class GlobalExceptionHandlerTest {

  @Autowired private MockMvc mockMvc;

  @Test
  @DisplayName("ApiException은 ErrorResponse(code/message/timestamp)로 매핑된다")
  void apiException_mapsToErrorResponse() throws Exception {
    mockMvc
        .perform(get("/test/api-ex").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("bad"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("NoSuchElementException은 NOT_FOUND로 매핑된다")
  void noSuchElement_mapsToNotFound() throws Exception {
    mockMvc
        .perform(get("/test/not-found").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("검증 실패는 INVALID_REQUEST로 매핑된다")
  void validationFailure_mapsToInvalidRequest() throws Exception {
    mockMvc
        .perform(get("/test/validate").queryParam("name", " ").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @RestController
  static class TestController {
    @GetMapping("/test/api-ex")
    String apiEx() {
      throw new ApiException(ErrorCode.INVALID_REQUEST, "bad");
    }

    @GetMapping("/test/not-found")
    String notFound() {
      throw new NoSuchElementException("missing");
    }

    @GetMapping("/test/validate")
    String validate(@RequestParam String name) {
      if (name == null || name.trim().isEmpty()) {
        throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid request");
      }
      return "ok";
    }
  }
}

