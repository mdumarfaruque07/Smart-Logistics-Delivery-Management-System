package logistics.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/warehouses/{warehouseId}/inventory/{sku}")
class StockController {
    private final StockRepository stock;

    StockController(StockRepository stock) {
        this.stock = stock;
    }

    record Stock(long warehouseId, String sku, int availableQuantity) {}
    record UpdateStock(JsonNode availableQuantity) {}

    @GetMapping
    Stock get(@PathVariable long warehouseId, @PathVariable String sku) {
        int quantity = stock.findQuantity(warehouseId, sku)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inventory row not found"));
        return new Stock(warehouseId, sku, quantity);
    }

    @PutMapping
    Stock set(@PathVariable long warehouseId, @PathVariable String sku, @RequestBody UpdateStock update) {
        JsonNode quantity = update.availableQuantity();
        if (quantity == null || !quantity.isIntegralNumber() || !quantity.canConvertToInt() || quantity.intValue() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "availableQuantity must be a non-negative integer");
        }
        if (!stock.setQuantity(warehouseId, sku, quantity.intValue())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Warehouse or product not found");
        }
        return new Stock(warehouseId, sku, quantity.intValue());
    }
}
