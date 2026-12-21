package tomato;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class Err {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException e) {
        return out(e.getStatusCode().value(), "REQUEST_FAILED", e.getReason());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<?> bad(Exception e) {
        return out(400, "VALIDATION_ERROR", "Invalid request body");
    }

    private ResponseEntity<?> out(int s, String c, String m) {
        return ResponseEntity.status(s).body(Map.of("error", Map.of("code", c, "message", String.valueOf(m))));
    }
}
