package tomato;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableMethodSecurity
public class Sec {
    @Bean
    PasswordEncoder enc() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity h, Jwt j) throws Exception {
        return h.csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/auth/**", "/api/payments/webhook", "/api/eval/actors", "/docs", "/swagger-ui/**", "/v3/api-docs/**", "/error").permitAll()
                .requestMatchers("/api/riders/surge", "/api/surge/**", "/surge/**").hasAnyRole("ADMIN", "RESTAURANT")
                .anyRequest().authenticated())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((q, r, x) -> send(r, 401, "UNAUTHORIZED"))
                .accessDeniedHandler((q, r, x) -> send(r, 403, "FORBIDDEN")))
            .addFilterBefore(filter(j), UsernamePasswordAuthenticationFilter.class)
            .build();
    }

    @Bean
    CommandLineRunner seed(Users us, PasswordEncoder pe, @Value("${admin.pass}") String p) {
        return a -> {
            if (!p.isBlank() && us.findByEmail("admin@tomato.test").isEmpty())
                us.save(new User("admin@tomato.test", pe.encode(p), Role.ADMIN));
        };
    }

    private static void send(HttpServletResponse r, int s, String c) throws IOException {
        r.setStatus(s);
        r.setContentType("application/json");
        r.getWriter().write("{\"error\":{\"code\":\"" + c + "\",\"message\":\"" + c + "\"}}");
    }

    private static OncePerRequestFilter filter(Jwt j) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest q, HttpServletResponse r, FilterChain f)
                    throws ServletException, IOException {
                var h = q.getHeader("Authorization");
                if (h != null && h.startsWith("Bearer ")) {
                    try {
                        var c = j.read(h.substring(7));
                        var role = new SimpleGrantedAuthority("ROLE_" + c.get("role"));
                        SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(c.getSubject(), null, List.of(role)));
                    } catch (RuntimeException e) {
                        SecurityContextHolder.clearContext();
                    }
                }
                f.doFilter(q, r);
            }
        };
    }
}
