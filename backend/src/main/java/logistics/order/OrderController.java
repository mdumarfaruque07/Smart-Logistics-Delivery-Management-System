package logistics.order;

import logistics.inventory.Cart;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;

@RestController
class OrderController {
    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    record Checkout(String deliveryAddress, List<Cart.Item> items) {}

    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderService.PlacedOrder place(Principal customer, @RequestBody Checkout checkout) {
        if (checkout.deliveryAddress() == null || checkout.deliveryAddress().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Delivery address is required");
        }
        return orders.place(customer.getName(), checkout.deliveryAddress().strip(), new Cart(checkout.items()));
    }
}
