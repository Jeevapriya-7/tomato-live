package tomato;

import jakarta.persistence.*;

@Entity
public class Evt {
    @Id
    public String id;

    public Evt() {}

    public Evt(String id) {
        this.id = id;
    }
}
