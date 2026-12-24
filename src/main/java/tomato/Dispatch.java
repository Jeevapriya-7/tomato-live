package tomato;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
        Set<Long> seen = new HashSet<>();
        Long oid;
        while ((oid = q.poll()) != null) {
            if (seen.add(oid)) tryOffer(oid);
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
        // DB-backed recovery: re-enqueue READY unassigned orders without a PENDING offer
        for (Long oid : os.unassignedReady()) {
            boolean hasPending = fs.findByOrderId(oid).stream()
                .anyMatch(f -> "PENDING".equals(f.status) && f.expiresAt.isAfter(Instant.now()));
            if (!hasPending) q.offer(oid);
        }
    }

    void tryOffer(long oid) {
        var o = os.findById(oid).orElse(null);
        if (o == null || o.status != St.READY || o.riderId != null) return;
        boolean hasPending = fs.findByOrderId(oid).stream()
            .anyMatch(f -> "PENDING".equals(f.status) && f.expiresAt.isAfter(Instant.now()));
        if (hasPending) return;

        var u = us.findById(o.restaurantId).orElse(null);
        double lat = (u != null && u.lat != null) ? u.lat : 11.34;
        double lng = (u != null && u.lng != null) ? u.lng : 77.72;
        var tried = new HashSet<Long>();
        for (var f : fs.findByOrderId(oid)) tried.add(f.riderId);

        int backlog = os.unassignedReady().size();
        double radiusKm = (backlog >= 3) ? 15.0 : 10.0;
        Long batchRiderId = null;
        Long fallbackRiderId = null;
        for (var n : ls.near(lat, lng, radiusKm, 20)) {
            if (tried.contains(n.id())) continue;
            var r = us.findById(n.id()).orElse(null);
            int c = (r != null && r.cap != null && r.cap > 0) ? r.cap : 2;
            long activeCount = os.active(n.id());
            if (activeCount >= c) continue;
            // Prioritize a rider who already has an active order (2-order batching)
            if (activeCount > 0 && batchRiderId == null) {
                batchRiderId = n.id();
                break;
            }
            if (fallbackRiderId == null) {
                fallbackRiderId = n.id();
            }
        }
        Long chosen = (batchRiderId != null) ? batchRiderId : fallbackRiderId;
        if (chosen != null) {
            var f = new Offer();
            f.orderId = oid;
            f.riderId = chosen;
            f.status = "PENDING";
            f.expiresAt = Instant.now().plusSeconds(30);
            fs.save(f);
            return;
        }
        // No rider found right now: sweep() will pick it up again from DB in ~2s
    }

    @Transactional
    public Map<String, Object> accept(long riderId, long offerId) {
        // Lock order consistently: 1) rider row, 2) offer row, 3) order row
        var r = us.lock(riderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rider not found"));
        var f = fs.lock(offerId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offer not found"));
        if (!f.riderId.equals(riderId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your offer");
        if (!"PENDING".equals(f.status)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer not pending");
        if (f.expiresAt.isBefore(Instant.now())) {
            f.status = "EXPIRED";
            fs.save(f);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer expired");
        }
        var o = os.lock(f.orderId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (o.status != St.READY) throw new ResponseStatusException(HttpStatus.CONFLICT, "Order is not READY");
        if (o.riderId != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Order already assigned");
        int c = (r.cap != null && r.cap > 0) ? r.cap : 2;
        if (os.active(riderId) >= c) throw new ResponseStatusException(HttpStatus.CONFLICT, "Rider at capacity");

        f.status = "ACCEPTED";
        o.riderId = riderId;
        fs.save(f);
        os.save(o);
        fs.cancelOthers(o.id, f.id);
        return Map.of("offer_id", f.id, "order_id", o.id, "status", "ACCEPTED");
    }
}