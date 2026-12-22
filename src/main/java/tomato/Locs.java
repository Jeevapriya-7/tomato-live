package tomato;

import java.time.Instant;
import java.util.*;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoRadiusCommandArgs;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class Locs {
    public record Near(long id, double km) {}

    private static final String G = "riders:geo";
    private static final String S = "riders:seen";
    private static final long TTL = 60;
    private final StringRedisTemplate r;

    Locs(StringRedisTemplate r) {
        this.r = r;
    }

    public void ping(long id, double lat, double lng) {
        String m = String.valueOf(id);
        r.opsForGeo().add(G, new Point(lng, lat), m);
        r.opsForZSet().add(S, m, Instant.now().getEpochSecond());
    }

    public boolean online(long id) {
        Double t = r.opsForZSet().score(S, String.valueOf(id));
        return t != null && t >= Instant.now().getEpochSecond() - TTL;
    }

    public Optional<Point> pos(long id) {
        var l = r.opsForGeo().position(G, String.valueOf(id));
        return l == null || l.isEmpty() || l.get(0) == null ? Optional.empty() : Optional.of(l.get(0));
    }

    public List<Near> near(double lat, double lng, double km, int n) {
        var res = r.opsForGeo().radius(G,
            new Circle(new Point(lng, lat), new Distance(km, Metrics.KILOMETERS)),
            GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().sortAscending().limit(n * 3L));
        var out = new ArrayList<Near>();
        if (res == null) return out;
        for (var x : res.getContent()) {
            long id = Long.parseLong(x.getContent().getName());
            if (out.size() < n && online(id)) out.add(new Near(id, x.getDistance().getValue()));
        }
        return out;
    }

    @Scheduled(fixedDelay = 10000)
    void sweep() {
        long cut = Instant.now().getEpochSecond() - TTL;
        var old = r.opsForZSet().rangeByScore(S, 0, cut);
        if (old == null || old.isEmpty()) return;
        r.opsForGeo().remove(G, old.toArray(new String[0]));
        r.opsForZSet().remove(S, old.toArray());
    }
}
