package tomato;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static class Bucket {
        volatile long windowStart;
        final AtomicInteger count = new AtomicInteger(0);
    }

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private static final int MAX_REQ = 300;
    private static final long WINDOW_MS = 60_000L;

    private String clientKey(HttpServletRequest req) {
        String auth = req.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ") && auth.length() > 16) {
            return "tok:" + Integer.toHexString(auth.hashCode());
        }
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return "ip:" + xff.split(",")[0].trim();
        }
        return "ip:" + req.getRemoteAddr();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        if (path.startsWith("/api/orders") || path.startsWith("/api/support")) {
            String key = clientKey(req) + ":" + (path.startsWith("/api/support") ? "sup" : "ord");
            long now = System.currentTimeMillis();
            Bucket b = buckets.computeIfAbsent(key, k -> {
                Bucket nb = new Bucket();
                nb.windowStart = now;
                return nb;
            });
            synchronized (b) {
                if (now - b.windowStart > WINDOW_MS) {
                    b.windowStart = now;
                    b.count.set(0);
                }
                if (b.count.incrementAndGet() > MAX_REQ) {
                    res.setStatus(429);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Try again in a minute.\"}}");
                    return;
                }
            }
        }
        chain.doFilter(req, res);
    }
}