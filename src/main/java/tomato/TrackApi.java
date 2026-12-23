package tomato;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/orders")
public class TrackApi {
    private final Orders os;
    private final Users us;
    private final Locs ls;
    private final ScheduledExecutorService exec = Executors.newScheduledThreadPool(2);

    public TrackApi(Orders os, Users us, Locs ls) {
        this.os = os;
        this.us = us;
        this.ls = ls;
    }

    private boolean canView(Ord o, Authentication a) {
        if (a == null) return false;
        if (a.getAuthorities().stream().anyMatch(x -> x.getAuthority().contains("ADMIN"))) return true;
        String uid = a.getName();
        return uid.equals(String.valueOf(o.customerId))
            || uid.equals(String.valueOf(o.restaurantId))
            || (o.riderId != null && uid.equals(String.valueOf(o.riderId)));
    }

    private static double distKm(double lat1, double lng1, double lat2, double lng2) {
        double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
            * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    @GetMapping(value = "/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter track(@PathVariable Long id, Authentication a) {
        var initial = os.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!canView(initial, a)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed to track this order");
        }
        SseEmitter em = new SseEmitter(120_000L);
        ScheduledFuture<?>[] holder = new ScheduledFuture<?>[1];
        Runnable send = () -> {
            try {
                var o = os.findById(id).orElse(null);
                if (o == null) {
                    em.complete();
                    return;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("order_id", o.id);
                m.put("status", o.status.name());
                m.put("rider_id", o.riderId);
                if (o.riderId != null) {
                    var p = ls.pos(o.riderId);
                    if (p.isPresent()) {
                        double rLat = p.get().getY();
                        double rLng = p.get().getX();
                        m.put("lat", rLat);
                        m.put("lng", rLng);
                        var rest = us.findById(o.restaurantId).orElse(null);
                        double dLat = (rest != null && rest.lat != null) ? rest.lat : 11.34;
                        double dLng = (rest != null && rest.lng != null) ? rest.lng : 77.72;
                        double km = distKm(rLat, rLng, dLat, dLng);
                        int etaMin = Math.max(1, (int) Math.ceil((km / 25.0) * 60.0));
                        m.put("distance_km", Math.round(km * 100.0) / 100.0);
                        m.put("eta_min", etaMin);
                    }
                }
                em.send(SseEmitter.event().name("track").data(m));
                if (o.status == St.DELIVERED || o.status == St.CANCELLED) {
                    if (holder[0] != null) holder[0].cancel(false);
                    em.complete();
                }
            } catch (IOException | RuntimeException e) {
                if (holder[0] != null) holder[0].cancel(false);
                em.complete();
            }
        };
        holder[0] = exec.scheduleAtFixedRate(send, 0, 3, TimeUnit.SECONDS);
        em.onCompletion(() -> { if (holder[0] != null) holder[0].cancel(false); });
        em.onTimeout(() -> { if (holder[0] != null) holder[0].cancel(false); });
        return em;
    }
}