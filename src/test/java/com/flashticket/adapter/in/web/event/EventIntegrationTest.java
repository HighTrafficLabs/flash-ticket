package com.flashticket.adapter.in.web.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Event 도메인 E2E 통합 테스트.
 *
 * <p>PostgreSQL Testcontainer 위에서 생성 → 단건 조회 → 목록 조회 흐름을 검증한다.
 */
@IntegrationTest
@AutoConfigureMockMvc
class EventIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Test
  @DisplayName("이벤트 생성 → 단건 조회 → 목록 조회 E2E 흐름")
  void createThenGetThenList() throws Exception {
    // 1. 이벤트 생성
    MvcResult createResult =
        mockMvc
            .perform(
                post("/api/v1/events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "title": "스프링 콘서트",
                          "description": "통합 테스트 이벤트",
                          "startAt": "2030-06-01T18:00:00Z",
                          "endAt": "2030-06-01T21:00:00Z",
                          "status": "DRAFT"
                        }
                        """))
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.title").value("스프링 콘서트"))
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andReturn();

    // Location 헤더에서 이벤트 ID 추출
    String location = createResult.getResponse().getHeader("Location");
    assertThat(location).isNotNull().startsWith("/api/v1/events/");

    // 2. 단건 조회
    mockMvc
        .perform(get(location).accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("스프링 콘서트"))
        .andExpect(jsonPath("$.description").value("통합 테스트 이벤트"))
        .andExpect(jsonPath("$.status").value("DRAFT"));

    // 3. 목록 조회
    mockMvc
        .perform(
            get("/api/v1/events")
                .param("page", "0")
                .param("size", "10")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].title").value("스프링 콘서트"));
  }

  @Test
  @DisplayName("존재하지 않는 이벤트 조회 시 404를 반환한다")
  void getEvent_whenNotFound_returns404() throws Exception {
    mockMvc
        .perform(get("/api/v1/events/999999999").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  @DisplayName("잘못된 요청으로 이벤트 생성 시 400을 반환한다")
  void createEvent_whenInvalid_returns400() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "title": "",
                      "startAt": "2030-06-01T18:00:00Z",
                      "endAt": "2030-06-01T21:00:00Z",
                      "status": "DRAFT"
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }
}
