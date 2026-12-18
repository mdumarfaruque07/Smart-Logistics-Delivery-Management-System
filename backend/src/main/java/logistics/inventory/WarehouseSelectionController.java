package logistics.inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class WarehouseSelectionController {
    private final StockRepository stock;

    WarehouseSelectionController(StockRepository stock) {
        this.stock = stock;
    }

    record Item(String sku, JsonNode quantity) {}
    record Cart(List<Item> items) {}
    record Selection(long warehouseId) {}

    @PostMapping("/api/warehouses/select")
    Selection select(@RequestBody Cart cart) {
        if (cart.items() == null || cart.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one item is required");
        }
        Map<String, Long> requested = new LinkedHashMap<>();
        for (Item item : cart.items()) {
            if (item == null || item.sku() == null || item.sku().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each item needs a SKU");
            }
            JsonNode quantity = item.quantity();
            if (quantity == null || !quantity.isIntegralNumber() || !quantity.canConvertToInt() || quantity.intValue() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be a positive integer");
            }
            requested.merge(item.sku(), quantity.longValue(), Long::sum);
        }
        return stock.selectWarehouse(requested).map(Selection::new)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No warehouse can fill this cart"));
    }
}
