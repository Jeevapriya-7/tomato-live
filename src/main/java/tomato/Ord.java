package tomato;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(columnNames = {"customer_id", "idem_key"}))
public class Ord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public Long customerId;
    public Long restaurantId;
    public Long riderId;
    @Enumerated(EnumType.STRING)
    public St status = St.PLACED;
    public long total;
    public boolean paid;
    public String idemKey;
    public Instant created = Instant.now();
}
