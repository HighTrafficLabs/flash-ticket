package com.flashticket.adapter.in.web.inventory;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.CreateInventoryUseCase.CreateInventoryCommand;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase.DeductStockCommand;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase.RestoreStockCommand;
import com.flashticket.domain.inventory.Inventory;
import com.flashticket.domain.inventory.Stock;
import com.flashticket.global.exception.ApiException;
import com.flashticket.global.exception.ErrorCode;
import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InventoryController.class)
class InventoryControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CreateInventoryUseCase createInventoryUseCase;

  @MockitoBean private DeductStockUseCase deductStockUseCase;

  @MockitoBean private RestoreStockUseCase restoreStockUseCase;

  @MockitoBean private GetInventoryUseCase getInventoryUseCase;

  private static Inventory sampleInventory() {
    return Inventory.reconstitute(1L, 10L, "VIP", new Stock(100, 100));
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory 는 재고를 생성하고 201 과 Location 헤더를 반환한다")
  void createInventory_createsAndReturns201() throws Exception {
    given(createInventoryUseCase.createInventory(any(CreateInventoryCommand.class)))
        .willReturn(sampleInventory());

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "seatCategory": "VIP",
                      "totalQuantity": 100
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/events/10/inventory?seatCategory=VIP"))
        .andExpect(jsonPath("$.id").isString())
        .andExpect(jsonPath("$.id").value("1"))
        .andExpect(jsonPath("$.eventId").isString())
        .andExpect(jsonPath("$.eventId").value("10"))
        .andExpect(jsonPath("$.seatCategory").value("VIP"))
        .andExpect(jsonPath("$.totalQuantity").value(100))
        .andExpect(jsonPath("$.remainingQuantity").value(100));
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory 는 seatCategory 가 blank 이면 400 을 반환한다")
  void createInventory_whenBlankSeatCategory_returnsBadRequest() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/events/10/inventory")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "seatCategory": "  ",
                      "totalQuantity": 100
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.message").exists())
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory 는 중복 재고 생성 시 409 를 반환한다")
  void createInventory_whenDuplicate_returns409() throws Exception {
    given(createInventoryUseCase.createInventory(any(CreateInventoryCommand.class)))
        .willThrow(new ApiException(ErrorCode.DUPLICATE_INVENTORY, "Duplicate inventory"));

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "seatCategory": "VIP",
                      "totalQuantity": 100
                    }
                    """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_INVENTORY"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("GET /api/v1/events/{eventId}/inventory 는 재고를 조회해 200 으로 응답한다")
  void getInventory_returnsInventory() throws Exception {
    given(getInventoryUseCase.getInventory(10L, "VIP")).willReturn(sampleInventory());

    mockMvc
        .perform(
            get("/api/v1/events/10/inventory")
                .param("seatCategory", "VIP")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").isString())
        .andExpect(jsonPath("$.id").value("1"))
        .andExpect(jsonPath("$.eventId").isString())
        .andExpect(jsonPath("$.eventId").value("10"))
        .andExpect(jsonPath("$.seatCategory").value("VIP"))
        .andExpect(jsonPath("$.totalQuantity").value(100))
        .andExpect(jsonPath("$.remainingQuantity").value(100));
  }

  @Test
  @DisplayName("GET /api/v1/events/{eventId}/inventory 는 재고가 없으면 404 를 반환한다")
  void getInventory_whenNotFound_returns404() throws Exception {
    given(getInventoryUseCase.getInventory(99L, "VIP"))
        .willThrow(new ApiException(ErrorCode.NOT_FOUND, "Inventory not found"));

    mockMvc
        .perform(
            get("/api/v1/events/99/inventory")
                .param("seatCategory", "VIP")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("Inventory not found"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("GET /api/v1/events/{eventId}/inventory 는 seatCategory 파라미터 누락 시 400 을 반환한다")
  void getInventory_whenMissingSeatCategory_returnsBadRequest() throws Exception {
    mockMvc
        .perform(get("/api/v1/events/10/inventory").accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/deduct 는 재고를 차감하고 200 으로 응답한다")
  void deductStock_deductsAndReturns200() throws Exception {
    Inventory deducted = Inventory.reconstitute(1L, 10L, "VIP", new Stock(100, 90));
    given(deductStockUseCase.deductStock(any(DeductStockCommand.class))).willReturn(deducted);

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/deduct")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 10}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.remainingQuantity").value(90));
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/deduct 는 quantity=0 이면 400 을 반환한다")
  void deductStock_whenQuantityZero_returnsBadRequest() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/deduct")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 0}
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/deduct 는 재고가 없으면 404 를 반환한다")
  void deductStock_whenNotFound_returns404() throws Exception {
    given(deductStockUseCase.deductStock(any(DeductStockCommand.class)))
        .willThrow(new ApiException(ErrorCode.NOT_FOUND, "Inventory not found"));

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/deduct")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 1}
                    """))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/deduct 는 재고 부족이면 409 를 반환한다")
  void deductStock_whenInsufficientStock_returns409() throws Exception {
    given(deductStockUseCase.deductStock(any(DeductStockCommand.class)))
        .willThrow(new ApiException(ErrorCode.INSUFFICIENT_STOCK, "Insufficient stock"));

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/deduct")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 999}
                    """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
        .andExpect(jsonPath("$.timestamp").exists());
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory 는 DB Unique 제약 위반 시 409 를 반환한다")
  void createInventory_whenDbUniqueViolation_returns409() throws Exception {
    given(createInventoryUseCase.createInventory(any(CreateInventoryCommand.class)))
        .willThrow(
            new DataIntegrityViolationException(
                "uk_inventories_event_seat", new SQLException("duplicate", "23505")));

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"seatCategory": "VIP", "totalQuantity": 100}
                    """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_INVENTORY"));
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/restore 는 총량 초과 복원 시 400 을 반환한다")
  void restoreStock_whenExceedsTotal_returnsBadRequest() throws Exception {
    given(restoreStockUseCase.restoreStock(any(RestoreStockCommand.class)))
        .willThrow(
            new IllegalStateException("Restored quantity exceeds total: restored=140, total=100"));

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/restore")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 999}
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  @DisplayName("POST /api/v1/events/{eventId}/inventory/restore 는 재고를 복원하고 200 으로 응답한다")
  void restoreStock_restoresAndReturns200() throws Exception {
    Inventory restored = Inventory.reconstitute(1L, 10L, "VIP", new Stock(100, 100));
    given(restoreStockUseCase.restoreStock(any(RestoreStockCommand.class))).willReturn(restored);

    mockMvc
        .perform(
            post("/api/v1/events/10/inventory/restore")
                .param("seatCategory", "VIP")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"quantity": 10}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.remainingQuantity").value(100));
  }
}
