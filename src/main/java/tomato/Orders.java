package tomato;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface Orders extends JpaRepository<Ord, Long> {
    Optional<Ord> findByCustomerIdAndIdemKey(Long c, String k);

    @Modifying @Transactional
    @Query("update Ord o set o.status=:b where o.id=:id and o.status=:a")
    int move(@Param("id") Long id, @Param("a") St a, @Param("b") St b);

    @Modifying @Transactional
    @Query("update Ord o set o.paid=true where o.id=:id and o.paid=false")
    int pay(@Param("id") Long id);

    @Query("select count(o) from Ord o where o.riderId=:r and o.status in (tomato.St.READY, tomato.St.PICKED_UP)")
    long active(@Param("r") Long r);

    @Query("select o.id from Ord o where o.status = tomato.St.READY and o.riderId is null")
    List<Long> unassignedReady();

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Ord o where o.id=:id")
    Optional<Ord> lock(@Param("id") Long id);
}