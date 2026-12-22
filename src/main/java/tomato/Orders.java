package tomato;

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
}
