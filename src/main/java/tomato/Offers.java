package tomato;

import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface Offers extends JpaRepository<Offer, Long> {
    List<Offer> findByRiderIdAndStatusAndExpiresAtAfter(Long riderId, String status, Instant now);
    List<Offer> findByOrderId(Long orderId);
    List<Offer> findByStatusAndExpiresAtBefore(String status, Instant now);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Offer f where f.id=:id")
    Optional<Offer> lock(@Param("id") Long id);

    @Modifying @Transactional
    @Query("update Offer f set f.status='CANCELLED' where f.orderId=:oid and f.status='PENDING' and f.id<>:keep")
    int cancelOthers(@Param("oid") Long oid, @Param("keep") Long keep);
}
