package tomato;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(unique = true, nullable = false)
    public String email;
    public String pass;
    @Enumerated(EnumType.STRING)
    public Role role;
    public Integer cap;
    public Double lat;
    public Double lng;

    public User() {}

    public User(String email, String pass, Role role) {
        this.email = email;
        this.pass = pass;
        this.role = role;
    }
}
