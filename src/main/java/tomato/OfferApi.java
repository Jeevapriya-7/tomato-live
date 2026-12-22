package tomato;

import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/riders")
public class OfferApi {
    private final Offers fs;
    private final Dispatch dp;

    public OfferApi(Offers fs, Dispatch dp) {
        this.fs = fs;
        this.dp = dp;
    }

    @GetMapping("/{id}/offers")
    public Map<String, Object> list(@PathVariable Long id, Authentication a) {
        var list = fs.findByRiderIdAndStatusAndExpiresAtAfter(id, "PENDING", Instant.now())
            .stream()
            .map(f -> Map.<String, Object>of("offer_id", f.id, "order_id", f.orderId))
            .toList();
        return Map.of("offers", list);
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    public Map<String, Object> accept(@PathVariable Long id, @PathVariable Long offerId, Authentication a) {
        if (!a.getName().equals(String.valueOf(id))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your rider id");
        }
        return dp.accept(id, offerId);
    }
}
