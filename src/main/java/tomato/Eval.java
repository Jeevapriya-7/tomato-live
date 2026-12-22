package tomato;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.util.*;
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

    Eval(Users us, PasswordEncoder pe, Jwt j) {
        this.us = us;
        this.pe = pe;
        this.j = j;
    }

    @PostMapping("/api/eval/actors")
    Map<String, Object> make(@RequestBody Req b) {
        if (!on) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found");
        String h = pe.encode(UUID.randomUUID().toString());
        int cap = b.riderCapacity() == null ? 2 : b.riderCapacity();
        return Map.of(
            "riders", gen(b.riders(), Role.RIDER, cap, h),
            "restaurants", gen(b.restaurants(), Role.RESTAURANT, null, h),
            "customers", gen(b.customers(), Role.CUSTOMER, null, h));
    }

    private List<Map<String, Object>> gen(Integer n, Role r, Integer cap, String h) {
        int c = n == null ? 0 : Math.min(n, 1000);
        var l = new ArrayList<User>();
        for (int i = 0; i < c; i++) {
            var u = new User(r.name().toLowerCase() + i + "-" + UUID.randomUUID() + "@eval.test", h, r);
            u.cap = cap;
            l.add(u);
        }
        us.saveAll(l);
        return l.stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id);
            m.put("token", j.make(u));
            if (cap != null) m.put("capacity", cap);
            return m;
        }).toList();
    }
}
