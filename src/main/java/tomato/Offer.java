package tomato;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "offers")
public class Offer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long orderId;
    public Long riderId;
    public String status = "PENDING";
    public Instant expiresAt;
    public Instant created = Instant.now();
}
