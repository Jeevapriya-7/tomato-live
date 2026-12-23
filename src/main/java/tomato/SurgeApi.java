package tomato;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/riders")
public class SurgeApi {
    private final Orders os;

    public SurgeApi(Orders os) {
        this.os = os;
    }

    @GetMapping("/surge")
    public Map<String, Object> surge() {
        List<Ord> all = os.findAll();
        long unassignedReady = 0;
        long activeRiders = 0;
        for (Ord o : all) {
            if (o.status == St.READY && o.riderId == null) unassignedReady++;
            if (o.riderId != null && (o.status == St.READY || o.status == St.PICKED_UP)) activeRiders++;
        }

        double ratio = activeRiders == 0 ? unassignedReady : (double) unassignedReady / activeRiders;
        double multiplier = 1.0;
        int radiusKm = 3;
        String level = "NORMAL";

        if (ratio >= 2.0 || unassignedReady >= 10) {
            multiplier = 1.5;
            radiusKm = 6;
            level = "HIGH";
        } else if (ratio >= 1.0 || unassignedReady >= 5) {
            multiplier = 1.25;
            radiusKm = 5;
            level = "MODERATE";
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("level", level);
        res.put("surge_multiplier", multiplier);
        res.put("dispatch_radius_km", radiusKm);
        res.put("unassigned_ready_orders", unassignedReady);
        res.put("active_assigned_orders", activeRiders);
        return res;
    }
}