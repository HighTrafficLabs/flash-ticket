package com.flashticket.adapter.in.web.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Inventory 도메인 E2E 통합 테스트. */
@IntegrationTest
@AutoConfigureMockMvc
class InventoryIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Test
  @DisplayName("존재하지 않는 이벤트에 재고를 만들면 404를 반환한다")
  void createInventory_whenEventMissing_returns404() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/events/999999999/inventory")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"seatCategory": "VIP", "totalQuantity": 100}
                    """))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }
}
