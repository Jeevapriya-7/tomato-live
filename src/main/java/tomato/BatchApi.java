package tomato;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/riders")
public class BatchApi {
    private final Orders os;
    private final Users us;

    public BatchApi(Orders os, Users us) {
        this.os = os;
        this.us = us;
    }

    private boolean isAdmin(Authentication a) {
        return a != null && a.getAuthorities().stream().anyMatch(x -> x.getAuthority().contains("ADMIN"));
    }

    @GetMapping("/{id}/batch-candidates")
    public Map<String, Object> candidates(@PathVariable Long id, Authentication a) {
        if (a == null || (!a.getName().equals(String.valueOf(id)) && !isAdmin(a))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your rider id");
        }
        var rider = us.findById(id).orElse(null);
        int cap = (rider != null && rider.cap != null) ? rider.cap : 2;
        List<Ord> all = os.findAll();

        List<Ord> active = new ArrayList<>();
        Set<Long> activeRestaurants = new HashSet<>();
        for (Ord o : all) {
            if (id.equals(o.riderId) && (o.status == St.READY || o.status == St.PICKED_UP)) {
                active.add(o);
                activeRestaurants.add(o.restaurantId);
            }
        }

        List<Object> batchList = new ArrayList<>();
        if (active.size() < cap) {
            for (Ord o : all) {
                if (o.riderId == null && o.status == St.READY && activeRestaurants.contains(o.restaurantId)) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("order_id", o.id);
                    m.put("restaurant_id", o.restaurantId);
                    m.put("total", o.total);
                    batchList.add(m);
                }
            }
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("rider_id", id);
        res.put("capacity", cap);
        res.put("active_orders", active.size());
        res.put("batch_candidates", batchList);
        return res;
    }
}