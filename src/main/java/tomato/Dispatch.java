package tomato;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Dispatch {
    private final BlockingQueue<Long> q = new LinkedBlockingQueue<>();
    private final Orders os;
    private final Offers fs;
    private final Users us;
    private final Locs ls;

    public Dispatch(Orders os, Offers fs, Users us, Locs ls) {
        this.os = os;
        this.fs = fs;
        this.us = us;
        this.ls = ls;
    }

    public void enqueue(long orderId) {
        q.offer(orderId);
    }

    @Scheduled(fixedDelay = 500)
    void work() {
        Long oid;
        while ((oid = q.poll()) != null) {
            tryOffer(oid);
        }
    }

    @Scheduled(fixedDelay = 2000)
    void sweep() {
        var exp = fs.findByStatusAndExpiresAtBefore("PENDING", Instant.now());
        for (var f : exp) {
            f.status = "EXPIRED";
            fs.save(f);
            q.offer(f.orderId);
        }
    }

    void tryOffer(long oid) {
        var o = os.findById(oid).orElse(null);
        if (o == null || o.status != St.READY || o.riderId != null) return;
        var u = us.findById(o.restaurantId).orElse(null);
        double lat = (u != null && u.lat != null) ? u.lat : 11.34;
        double lng = (u != null && u.lng != null) ? u.lng : 77.72;
        var tried = new HashSet<Long>();
        for (var f : fs.findByOrderId(oid)) tried.add(f.riderId);
        for (var n : ls.near(lat, lng, 10, 20)) {
            if (tried.contains(n.id())) continue;
            var r = us.findById(n.id()).orElse(null);
            int cap = (r != null && r.capacity > 0) ? r.capacity : 2;
            if (os.active(n.id()) >= cap) continue;
            var f = new Offer();
            f.orderId = oid;
            f.riderId = n.id();
            f.status = "PENDING";
            f.expiresAt = Instant.now().plusSeconds(30);
            fs.save(f);
            return;
        }
    }

    @Transactional
    public Map<String, Object> accept(long riderId, long offerId) {
        var f = fs.lock(offerId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offer not found"));
        if (!f.riderId.equals(riderId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your offer");
        if (!"PENDING".equals(f.status)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer not pending");
        if (f.expiresAt.isBefore(Instant.now())) {
            f.status = "EXPIRED";
            fs.save(f);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer expired");
        }
        var o = os.lock(f.orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (o.riderId != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Order already assigned");
        var r = us.findById(riderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rider not found"));
        int cap = r.capacity > 0 ? r.capacity : 2;
        if (os.active(riderId) >= cap) throw new ResponseStatusException(HttpStatus.CONFLICT, "Rider at capacity");
        f.status = "ACCEPTED";
        o.riderId = riderId;
        fs.save(f);
        os.save(o);
        fs.cancelOthers(o.id, f.id);
        return Map.of("offer_id", f.id, "order_id", o.id, "status", "ACCEPTED");
    }
}

@RestController
@RequestMapping("/api/riders")
class OfferApi {
    private final Offers fs;
    private final Dispatch dp;

    OfferApi(Offers fs, Dispatch dp) {
        this.fs = fs;
        this.dp = dp;
    }

    @GetMapping("/{id}/offers")
    Map<String, Object> list(@PathVariable Long id, Authentication a) {
        var list = fs.findByRiderIdAndStatusAndExpiresAtAfter(id, "PENDING", Instant.now())
            .stream()
            .map(f -> Map.<String, Object>of("offer_id", f.id, "order_id", f.orderId))
            .toList();
        return Map.of("offers", list);
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    Map<String, Object> accept(@PathVariable Long id, @PathVariable Long offerId, Authentication a) {
        if (!a.getName().equals(String.valueOf(id))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your rider id");
        }
        return dp.accept(id, offerId);
    }
}
