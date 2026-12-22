package tomato;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderApi {
    record Item(@NotBlank String name, @Min(1) int qty, @Min(0) long price) {}
    record New(@JsonAlias("restaurant_id") @NotNull Long restaurantId, @Valid List<Item> items, @Min(1) Long total) {}
    record Move(@NotNull St status) {}

    private final Orders os;
    private final Users us;
    private final Dispatch dp;

    OrderApi(Orders os, Users us, Dispatch dp) {
        this.os = os;
        this.us = us;
        this.dp = dp;
    }

    private static ResponseStatusException err(HttpStatus s, String m) {
        return new ResponseStatusException(s, m);
    }

    private static Role role(Authentication a) {
        return Role.valueOf(a.getAuthorities().iterator().next().getAuthority().substring(5));
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    ResponseEntity<Ord> create(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody New b, Authentication a) {
        Long cid = Long.valueOf(a.getName());
        var old = os.findByCustomerIdAndIdemKey(cid, key);
        if (old.isPresent()) return ResponseEntity.ok(old.get());
        us.findById(b.restaurantId()).filter(u -> u.role == Role.RESTAURANT)
            .orElseThrow(() -> err(HttpStatus.NOT_FOUND, "Restaurant not found"));
        long t = b.items() != null && !b.items().isEmpty()
            ? b.items().stream().mapToLong(i -> i.price() * i.qty()).sum()
            : (b.total() == null ? 0 : b.total());
        if (t <= 0) throw err(HttpStatus.BAD_REQUEST, "Items or total required");
        var o = new Ord();
        o.customerId = cid;
        o.restaurantId = b.restaurantId();
        o.total = t;
        o.idemKey = key;
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(os.saveAndFlush(o));
        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.ok(os.findByCustomerIdAndIdemKey(cid, key).orElseThrow());
        }
    }

    @PostMapping("/{id}/status")
    Ord move(@PathVariable Long id, @Valid @RequestBody Move b, Authentication a) {
        var o = os.findById(id).orElseThrow(() -> err(HttpStatus.NOT_FOUND, "Order not found"));
        Long uid = Long.valueOf(a.getName());
        var r = role(a);
        var from = o.status;
        var to = b.status();
        boolean mine = switch (to) {
            case ACCEPTED, READY -> r == Role.RESTAURANT && o.restaurantId.equals(uid);
            case PICKED_UP, DELIVERED -> r == Role.RIDER && uid.equals(o.riderId);
            case CANCELLED -> (r == Role.CUSTOMER && o.customerId.equals(uid)) || (r == Role.RESTAURANT && o.restaurantId.equals(uid));
            case PLACED -> false;
        };
        if (!mine && r != Role.ADMIN) throw err(HttpStatus.FORBIDDEN, "Not allowed for your role");
        boolean legal = switch (to) {
            case ACCEPTED -> from == St.PLACED;
            case READY -> from == St.ACCEPTED;
            case PICKED_UP -> from == St.READY;
            case DELIVERED -> from == St.PICKED_UP;
            case CANCELLED -> from == St.PLACED || from == St.ACCEPTED
                || (r == Role.ADMIN && from != St.DELIVERED && from != St.CANCELLED);
            case PLACED -> false;
        };
        if (!legal) throw err(HttpStatus.CONFLICT, "Illegal transition " + from + " to " + to);
        if (to == St.ACCEPTED && !o.paid) throw err(HttpStatus.CONFLICT, "Payment pending");
        if (os.move(id, from, to) == 0) throw err(HttpStatus.CONFLICT, "Order changed, retry");
        o.status = to;
        if (to == St.READY) dp.enqueue(id);
        return o;
    }

    @GetMapping("/{id}")
    Ord get(@PathVariable Long id, Authentication a) {
        var o = os.findById(id).orElseThrow(() -> err(HttpStatus.NOT_FOUND, "Order not found"));
        Long uid = Long.valueOf(a.getName());
        boolean ok = role(a) == Role.ADMIN || o.customerId.equals(uid) || o.restaurantId.equals(uid) || uid.equals(o.riderId);
        if (!ok) throw err(HttpStatus.FORBIDDEN, "Not your order");
        return o;
    }
}
