package binhjeremy.bankappspringcore.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Remembers which transfer an Idempotency-Key produced, so a retried request returns the original result
 * instead of moving the money twice. Keys are scoped to the sending account.
 */
@Entity
@Table(name = "idempotency_record",
        uniqueConstraints = @UniqueConstraint(name = "uk_idempotency_account_key",
                columnNames = {"account_id", "idempotency_key"}))
@Getter
@Setter
@NoArgsConstructor
public class IdempotencyRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    /** The request the key was first used with; a retry must match it exactly. */
    @Column(name = "to_username", nullable = false)
    private String toUsername;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "reference_id", nullable = false, length = 36)
    private String referenceId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
