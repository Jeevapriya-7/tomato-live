package tomato;

import org.springframework.data.jpa.repository.JpaRepository;

public interface Evts extends JpaRepository<Evt, String> {}
