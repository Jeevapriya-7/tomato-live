package tomato;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/riders")
public class Riders {
    record Ping(
        @NotNull @DecimalMin("-90") @DecimalMax("90") @JsonAlias("latitude") Double lat,
        @NotNull @DecimalMin("-180") @DecimalMax("180") @JsonAlias({"longitude", "lon"}) Double lng) {}

    private final Locs l;

    Riders(Locs l) {
        this.l = l;
    }

    private static void self(Long id, Authentication a) {
        boolean adm = a.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("ROLE_ADMIN"));
        if (!adm && !id.equals(Long.valueOf(a.getName())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your rider id");
    }

    @PostMapping("/{id}/location")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    Map<String, Object> ping(@PathVariable Long id, @Valid @RequestBody Ping b, Authentication a) {
        self(id, a);
        l.ping(id, b.lat(), b.lng());
        return Map.of("status", "ok");
    }

    @GetMapping("/{id}/status")
    Map<String, Object> st(@PathVariable Long id, Authentication a) {
        self(id, a);
        var m = new LinkedHashMap<String, Object>();
        m.put("online", l.online(id));
        l.pos(id).ifPresent(p -> {
            m.put("lat", p.getY());
            m.put("lng", p.getX());
        });
        return m;
    }

    @GetMapping("/nearby")
    @PreAuthorize("hasRole('ADMIN')")
    List<Locs.Near> nearby(@RequestParam double lat, @RequestParam double lng,
                           @RequestParam(defaultValue = "5") double km, @RequestParam(defaultValue = "10") int n) {
        return l.near(lat, lng, km, Math.min(n, 100));
    }
}
