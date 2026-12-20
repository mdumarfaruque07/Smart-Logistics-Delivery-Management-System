package logistics.inventory;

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

    record Selection(long warehouseId) {}

    @PostMapping("/api/warehouses/select")
    Selection select(@RequestBody Cart cart) {
        return stock.selectWarehouse(cart.quantities()).map(Selection::new)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No warehouse can fill this cart"));
    }
}
