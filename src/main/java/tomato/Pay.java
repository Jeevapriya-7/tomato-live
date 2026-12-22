package tomato;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class Pay {
    @Value("${webhook.secret}")
    private String sec;
    private final Orders os;
    private final Evts es;
    private final ObjectMapper om;

    Pay(Orders os, Evts es, ObjectMapper om) {
        this.os = os;
        this.es = es;
        this.om = om;
    }

    @PostMapping("/api/payments/webhook")
    Map<String, String> hook(@RequestBody String raw, @RequestHeader(value = "X-Signature", required = false) String sig) {
        if (!valid(raw, sig)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bad signature");
        try {
            var n = om.readTree(raw);
            String id = n.path("id").asText("");
            if (id.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing event id");
            if (!"payment.succeeded".equals(n.path("type").asText())) return Map.of("status", "ignored");
            if (es.existsById(id)) return Map.of("status", "duplicate");
            var d = n.path("data");
            var o = os.findById(d.path("order_id").asLong(-1))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
            if (d.path("amount").decimalValue().compareTo(BigDecimal.valueOf(o.total)) != 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount mismatch");
            os.pay(o.id);
            try {
                es.saveAndFlush(new Evt(id));
            } catch (DataIntegrityViolationException e) {
                return Map.of("status", "duplicate");
            }
            return Map.of("status", "processed");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bad payload");
        }
    }

    private boolean valid(String raw, String sig) {
        if (sig == null) return false;
        String t = null, v = null;
        for (String p : sig.split(",")) {
            var kv = p.trim().split("=", 2);
            if (kv.length == 2 && kv[0].equals("t")) t = kv[1];
            if (kv.length == 2 && kv[0].equals("v1")) v = kv[1];
        }
        if (t == null || v == null) return false;
        try {
            if (Math.abs(Instant.now().getEpochSecond() - Long.parseLong(t)) > 300) return false;
            var m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(sec.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String h = HexFormat.of().formatHex(m.doFinal((t + "." + raw).getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(h.getBytes(StandardCharsets.UTF_8), v.toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }
}
