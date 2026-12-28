package binhjeremy.bankappspringcore.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

// Column definitions must stay in sync with src/main/resources/db/migration (checked by ddl-auto=validate).
@Entity
@Getter
@Setter
@NoArgsConstructor
public class Account implements UserDetails {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String username;
    private String password;
    // Money: 17 integer digits + 2 decimals. Must match the @Digits limits on the request DTOs.
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    /** Consecutive wrong passwords since the last successful login or lock. */
    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    /** Login is refused until this time; null when the account is not locked. */
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    /**
     * Copied into every JWT as the "ver" claim. Incrementing it (password change, "log out everywhere")
     * invalidates every token issued before.
     */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @OneToMany(mappedBy = "account")
    private List<Transaction> transactions;

    @Transient
    private Collection<? extends GrantedAuthority> authorities;

    /** Spring Security checks this before the password, so a locked account cannot be brute-forced further. */
    @Override
    public boolean isAccountNonLocked() {
        return lockedUntil == null || !lockedUntil.isAfter(LocalDateTime.now());
    }
}
