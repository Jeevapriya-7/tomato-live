package tomato;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class Eval {
    record Near(double lat, double lng) {}
    record Req(Integer riders, Integer restaurants, Integer customers, Near near, @JsonAlias("rider_capacity") Integer riderCapacity) {}

    @Value("${eval.enabled}")
    private boolean on;
    private final Users us;
    private final PasswordEncoder pe;
    private final Jwt j;
    private final Locs lc;

    Eval(Users us, PasswordEncoder pe, Jwt j, Locs lc) {
        this.us = us;
        this.pe = pe;
        this.j = j;
        this.lc = lc;
    }

    @PostMapping("/api/eval/actors")
    Map<String, Object> make(@RequestBody Req b) {
        if (!on) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found");
        String h = pe.encode(UUID.randomUUID().toString());
        int cap = b.riderCapacity() == null ? 2 : b.riderCapacity();
        return Map.of(
            "riders", gen(b.riders(), Role.RIDER, cap, h, b.near()),
            "restaurants", gen(b.restaurants(), Role.RESTAURANT, null, h, b.near()),
            "customers", gen(b.customers(), Role.CUSTOMER, null, h, b.near()));
    }

    private static double jit() {
        return ThreadLocalRandom.current().nextDouble(-0.003, 0.003);
    }

    private List<Map<String, Object>> gen(Integer n, Role r, Integer cap, String h, Near nr) {
        int c = n == null ? 0 : Math.min(n, 1000);
        var l = new ArrayList<User>();
        for (int i = 0; i < c; i++) {
            var u = new User(r.name().toLowerCase() + i + "-" + UUID.randomUUID() + "@eval.test", h, r);
            u.cap = cap;
            if (nr != null) {
                u.lat = nr.lat() + jit();
                u.lng = nr.lng() + jit();
            }
            l.add(u);
        }
        us.saveAll(l);
        if (r == Role.RIDER && nr != null) l.forEach(u -> lc.ping(u.id, u.lat, u.lng));
        return l.stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id);
            m.put("token", j.make(u));
            if (cap != null) m.put("capacity", cap);
            return m;
        }).toList();
    }
}
