package tomato;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/support")
public class SupportApi {
    public record Ask(Long order_id, String question) {}

    private final Orders os;
    private final String apiKey;
    private final ObjectMapper om = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    public SupportApi(Orders os, @Value("${GEMINI_API_KEY:}") String apiKey) {
        this.os = os;
        this.apiKey = apiKey;
    }

    private boolean canView(Ord o, Authentication a) {
        if (a == null) return false;
        if (a.getAuthorities().stream().anyMatch(x -> x.getAuthority().contains("ADMIN"))) return true;
        String uid = a.getName();
        return uid.equals(String.valueOf(o.customerId))
            || uid.equals(String.valueOf(o.restaurantId))
            || (o.riderId != null && uid.equals(String.valueOf(o.riderId)));
    }

    private String classifyDelay(Ord o) {
        if (o == null) return "ORDER_NOT_FOUND";
        if (!o.paid && o.status == St.PLACED) return "PAYMENT_PENDING";
        if (o.status == St.ACCEPTED) return "PREP_TIME";
        if (o.status == St.READY && o.riderId == null) return "RIDER_NOT_ASSIGNED";
        if (o.status == St.CANCELLED) return "CANCELLED";
        return "ON_TIME";
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody Ask req, Authentication a) {
        String ctx = "No specific order provided.";
        String status = "UNKNOWN";
        Ord o = null;
        if (req.order_id() != null) {
            o = os.findById(req.order_id()).orElse(null);
            if (o != null) {
                if (!canView(o, a)) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed to view this order");
                }
                status = o.status.name();
                ctx = "Order #" + o.id + " | status: " + status
                    + " | paid: " + o.paid
                    + " | total: Rs." + o.total
                    + " | rider_id: " + (o.riderId == null ? "not assigned yet" : o.riderId);
            } else {
                ctx = "Order #" + req.order_id() + " was not found.";
            }
        }
        String delayReason = classifyDelay(o);

        String qText = (req.question() == null) ? "Where is my order?" : req.question();
        String prompt = "You are a helpful food delivery support assistant for Tomato Live. "
            + "Answer briefly in 2 lines based on this live order info: " + ctx
            + " | delay_reason: " + delayReason
            + " | Customer question: " + qText;

        String reply = callGemini(prompt);
        if (reply == null || reply.isBlank()) {
            reply = "Your order status is currently " + status + " (" + delayReason + "). " + ctx;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order_id", req.order_id() == null ? 0 : req.order_id());
        out.put("status", status);
        out.put("delay_reason", delayReason);
        out.put("reply", reply);
        return out;
    }

    private String callGemini(String prompt) {
        if (apiKey == null || apiKey.isBlank()) return null;
        try {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + apiKey;
            Map<String, Object> body = Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
            String json = om.writeValueAsString(body);
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return null;
            JsonNode root = om.readTree(res.body());
            return root.path("candidates").get(0).path("content").path("parts").get(0).path("text").asText();
        } catch (Exception e) {
            return null;
        }
    }
}