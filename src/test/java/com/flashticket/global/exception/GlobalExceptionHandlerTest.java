package com.flashticket.global.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.support.IntegrationTest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.sql.SQLException;
import java.util.NoSuchElementException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@IntegrationTest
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
  @DisplayName(
      "MethodArgumentNotValidException은 handleValidationException 경로로 INVALID_REQUEST 매핑된다")
  void validationFailure_mapsToInvalidRequest() throws Exception {
    mockMvc
        .perform(
            post("/test/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \" \"}")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("name: must not be blank"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("미처리 예외는 INTERNAL_ERROR로 매핑된다")
  void unhandledException_mapsToInternalError() throws Exception {
    mockMvc
        .perform(get("/test/unexpected").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.message").value("Internal error"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("IllegalArgumentException은 INVALID_REQUEST(400)로 매핑된다")
  void illegalArgument_mapsToInvalidRequest() throws Exception {
    mockMvc
        .perform(get("/test/illegal-arg").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("endAt must be after startAt"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("IllegalStateException은 INVALID_REQUEST(400)로 매핑된다")
  void illegalState_mapsToInvalidRequest() throws Exception {
    mockMvc
        .perform(get("/test/illegal-state").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("state conflict"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("DataIntegrityViolationException(유니크 위반 원인)은 DUPLICATE_INVENTORY(409)로 매핑된다")
  void dataIntegrityViolation_whenUniqueConstraint_mapsToDuplicateInventory() throws Exception {
    mockMvc
        .perform(get("/test/data-integrity-unique").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_INVENTORY"))
        .andExpect(jsonPath("$.message").value("Duplicate resource"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("DataIntegrityViolationException(원인 불명)은 INVALID_REQUEST(400)로 매핑된다")
  void dataIntegrityViolation_whenUnknown_mapsToInvalidRequest() throws Exception {
    mockMvc
        .perform(get("/test/data-integrity-unknown").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("Data constraint violation"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @ParameterizedTest(name = "SQLState {0} → {1} {2}")
  @CsvSource({
    "23505, 409, DUPLICATE_INVENTORY", // unique_violation
    "23503, 400, INVALID_REQUEST", // foreign_key_violation
    "23514, 400, INVALID_REQUEST", // check_violation
  })
  @DisplayName("Hibernate가 감싼 제약 위반은 유니크 위반일 때만 DUPLICATE_INVENTORY로 매핑된다")
  void hibernateConstraintViolation_isDuplicateOnlyWhenUnique(
      String sqlState, int expectedStatus, String expectedCode) throws Exception {
    mockMvc
        .perform(get("/test/hibernate-constraint/" + sqlState).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().is(expectedStatus))
        .andExpect(jsonPath("$.code").value(expectedCode));
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"eventId\":\"abc\",\"userId\":1}", "{\"eventId\":", "[]", ""})
  @DisplayName("숫자가 아닌 ID나 읽을 수 없는 본문은 파서 메시지 없이 INVALID_REQUEST(400)로 매핑된다")
  void unreadableBody_mapsToInvalidRequest(String body) throws Exception {
    mockMvc
        .perform(post("/api/v1/queue/enter").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("Malformed request body"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/v1/events/abc", "/api/v1/queue/status?eventId=abc&userId=1"})
  @DisplayName("경로·쿼리의 숫자가 아닌 ID는 어느 값이 잘못됐는지만 담아 INVALID_REQUEST(400)로 매핑된다")
  void nonNumericId_mapsToInvalidRequest(String uri) throws Exception {
    mockMvc
        .perform(get(uri).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").value("eventId: invalid value"));
  }

  @Test
  @DisplayName("없는 경로는 NOT_FOUND(404)로 매핑된다")
  void unknownPath_mapsToNotFound() throws Exception {
    mockMvc
        .perform(get("/api/v1/no-such-path").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("Resource not found"));
  }

  @Test
  @DisplayName("지원하지 않는 메서드는 Allow 헤더와 함께 METHOD_NOT_ALLOWED(405)로 매핑된다")
  void unsupportedMethod_mapsToMethodNotAllowed() throws Exception {
    mockMvc
        .perform(put("/api/v1/queue/enter").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().string("Allow", "POST"))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @RestController
  static class TestController {
    @GetMapping("/test/hibernate-constraint/{sqlState}")
    String hibernateConstraint(@PathVariable String sqlState) {
      throw new DataIntegrityViolationException(
          "could not execute statement",
          new ConstraintViolationException(
              "constraint", new SQLException("violation", sqlState), "some_constraint"));
    }

    @GetMapping("/test/api-ex")
    String apiEx() {
      throw new ApiException(ErrorCode.INVALID_REQUEST, "bad");
    }

    @GetMapping("/test/not-found")
    String notFound() {
      throw new NoSuchElementException("missing");
    }

    @PostMapping("/test/validate")
    String validate(@RequestBody @Valid NameRequest request) {
      return "ok";
    }

    @GetMapping("/test/unexpected")
    String unexpected() {
      throw new RuntimeException("unexpected failure");
    }

    @GetMapping("/test/illegal-arg")
    String illegalArg() {
      throw new IllegalArgumentException("endAt must be after startAt");
    }

    @GetMapping("/test/illegal-state")
    String illegalState() {
      throw new IllegalStateException("state conflict");
    }

    @GetMapping("/test/data-integrity-unique")
    String dataIntegrityUnique() {
      throw new DataIntegrityViolationException(
          "duplicate", new SQLException("unique violation", "23505"));
    }

    @GetMapping("/test/data-integrity-unknown")
    String dataIntegrityUnknown() {
      throw new DataIntegrityViolationException("constraint violation");
    }

    record NameRequest(@NotBlank String name) {}
  }
}
