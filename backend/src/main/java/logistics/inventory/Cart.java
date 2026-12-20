package logistics.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record Cart(List<Item> items) {
    public record Item(String sku, JsonNode quantity) {}

    public Map<String, Long> quantities() {
        if (items == null || items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one item is required");
        }
        Map<String, Long> requested = new LinkedHashMap<>();
        for (Item item : items) {
            if (item == null || item.sku() == null || item.sku().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each item needs a SKU");
            }
            JsonNode quantity = item.quantity();
            if (quantity == null || !quantity.isIntegralNumber() || !quantity.canConvertToInt() || quantity.intValue() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be a positive integer");
            }
            requested.merge(item.sku(), quantity.longValue(), Long::sum);
        }
        return requested;
    }
}
