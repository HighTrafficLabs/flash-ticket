package com.flashticket.adapter.in.web.inventory;

import com.flashticket.adapter.in.web.inventory.dto.InventoryCreateRequest;
import com.flashticket.adapter.in.web.inventory.dto.InventoryResponse;
import com.flashticket.adapter.in.web.inventory.dto.StockDeductRequest;
import com.flashticket.application.port.in.inventory.CreateInventoryUseCase;
import com.flashticket.application.port.in.inventory.CreateInventoryUseCase.CreateInventoryCommand;
import com.flashticket.application.port.in.inventory.DeductStockUseCase;
import com.flashticket.application.port.in.inventory.DeductStockUseCase.DeductStockCommand;
import com.flashticket.application.port.in.inventory.GetInventoryUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase;
import com.flashticket.application.port.in.inventory.RestoreStockUseCase.RestoreStockCommand;
import com.flashticket.domain.inventory.Inventory;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inventory REST 컨트롤러.
 *
 * <p>재고 생성, 조회, 차감, 복원 HTTP 엔드포인트를 제공한다.
 */
@RestController
@Validated
public class InventoryController {

  private final CreateInventoryUseCase createInventoryUseCase;
  private final DeductStockUseCase deductStockUseCase;
  private final RestoreStockUseCase restoreStockUseCase;
  private final GetInventoryUseCase getInventoryUseCase;

  public InventoryController(
      CreateInventoryUseCase createInventoryUseCase,
      DeductStockUseCase deductStockUseCase,
      RestoreStockUseCase restoreStockUseCase,
      GetInventoryUseCase getInventoryUseCase) {
    this.createInventoryUseCase = createInventoryUseCase;
    this.deductStockUseCase = deductStockUseCase;
    this.restoreStockUseCase = restoreStockUseCase;
    this.getInventoryUseCase = getInventoryUseCase;
  }

  @PostMapping("/api/v1/inventories")
  public ResponseEntity<InventoryResponse> createInventory(
      @RequestBody @Validated InventoryCreateRequest request) {
    CreateInventoryCommand command =
        new CreateInventoryCommand(
            request.eventId(), request.seatCategory(), request.totalQuantity());
    Inventory created = createInventoryUseCase.createInventory(command);
    URI location =
        URI.create(
            "/api/v1/events/"
                + created.getEventId()
                + "/inventory?seatCategory="
                + created.getSeatCategory());
    return ResponseEntity.created(location).body(InventoryResponse.from(created));
  }

  @GetMapping("/api/v1/events/{eventId}/inventory")
  public ResponseEntity<InventoryResponse> getInventory(
      @PathVariable Long eventId, @RequestParam String seatCategory) {
    Inventory inventory = getInventoryUseCase.getInventory(eventId, seatCategory);
    return ResponseEntity.ok(InventoryResponse.from(inventory));
  }

  @PostMapping("/api/v1/events/{eventId}/inventory/deduct")
  public ResponseEntity<InventoryResponse> deductStock(
      @PathVariable Long eventId,
      @RequestParam String seatCategory,
      @RequestBody @Validated StockDeductRequest request) {
    DeductStockCommand command = new DeductStockCommand(eventId, seatCategory, request.quantity());
    Inventory deducted = deductStockUseCase.deductStock(command);
    return ResponseEntity.ok(InventoryResponse.from(deducted));
  }

  @PostMapping("/api/v1/events/{eventId}/inventory/restore")
  public ResponseEntity<InventoryResponse> restoreStock(
      @PathVariable Long eventId,
      @RequestParam String seatCategory,
      @RequestBody @Validated StockDeductRequest request) {
    RestoreStockCommand command =
        new RestoreStockCommand(eventId, seatCategory, request.quantity());
    Inventory restored = restoreStockUseCase.restoreStock(command);
    return ResponseEntity.ok(InventoryResponse.from(restored));
  }
}
