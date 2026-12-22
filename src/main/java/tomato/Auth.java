package tomato;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class Auth {
    record Reg(@Email @NotBlank String email, @NotNull @Size(min = 6, max = 72) String password, @NotNull Role role, Double lat, Double lng) {}
    record Login(@NotBlank String email, @NotBlank String password) {}

    private final Users us;
    private final PasswordEncoder pe;
    private final Jwt j;

    Auth(Users us, PasswordEncoder pe, Jwt j) {
        this.us = us;
        this.pe = pe;
        this.j = j;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> reg(@Valid @RequestBody Reg b) {
        if (b.role() == Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin signup not allowed");
        if (us.findByEmail(b.email()).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already used");
        var n = new User(b.email(), pe.encode(b.password()), b.role());
        n.lat = b.lat();
        n.lng = b.lng();
        var u = us.save(n);
        return Map.of("id", u.id, "token", j.make(u));
    }

    @PostMapping("/auth/login")
    Map<String, Object> login(@Valid @RequestBody Login b) {
        var u = us.findByEmail(b.email())
            .filter(x -> pe.matches(b.password(), x.pass))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong email or password"));
        return Map.of("id", u.id, "token", j.make(u));
    }

    @GetMapping("/me")
    Map<String, Object> me(Authentication a) {
        return Map.of("id", Long.valueOf(a.getName()), "role", a.getAuthorities().iterator().next().getAuthority());
    }
}
