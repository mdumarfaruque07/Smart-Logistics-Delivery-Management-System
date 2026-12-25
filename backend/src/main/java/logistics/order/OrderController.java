package logistics.order;

import logistics.delivery.RouteEngine;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

@RestController
class OrderController {
    private final OrderService orders;
    private final RouteEngine routes;

    OrderController(OrderService orders, RouteEngine routes) {
        this.orders = orders;
        this.routes = routes;
    }

    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.CREATED)
    OrderService.PlacedOrder place(Principal customer, @RequestBody Checkout checkout,
                                  @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        if (key != null && !key.matches("[a-zA-Z0-9._:-]{1,128}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid idempotency key");
        }
        if (checkout.deliveryAddress() == null || checkout.deliveryAddress().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Delivery address is required");
        }
        if (checkout.destinationNode() != null && !routes.known(checkout.destinationNode())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown destination node");
        }
        return orders.place(customer.getName(), checkout, key);
    }

    @PostMapping("/api/orders/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(Principal customer, @PathVariable long id) {
        orders.cancel(customer.getName(), id);
    }
}
