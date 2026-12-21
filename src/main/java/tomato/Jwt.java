package tomato;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Jwt {
    private final SecretKey k;

    public Jwt(@Value("${jwt.secret}") String s) {
        k = Keys.hmacShaKeyFor(s.getBytes());
    }

    public String make(User u) {
        return Jwts.builder()
            .subject(u.id.toString())
            .claim("role", u.role.name())
            .expiration(new Date(System.currentTimeMillis() + 86400000))
            .signWith(k)
            .compact();
    }

    public Claims read(String t) {
        return Jwts.parser().verifyWith(k).build().parseSignedClaims(t).getPayload();
    }
}
