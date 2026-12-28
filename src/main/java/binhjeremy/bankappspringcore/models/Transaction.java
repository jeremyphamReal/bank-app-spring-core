package binhjeremy.bankappspringcore.models;

import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

// Column definitions must stay in sync with src/main/resources/db/migration (checked by ddl-auto=validate).
@Entity
@Table(name = "transaction",
        uniqueConstraints = @UniqueConstraint(name = "uk_transaction_reference_type",
                columnNames = {"reference_id", "type"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Shared by both legs of a transfer; unique per (reference, type). Shown to users as the transaction code. */
    @Column(name = "reference_id", nullable = false, length = 36)
    private String referenceId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    // Stored as VARCHAR (not a MySQL ENUM) so adding a TransactionType needs no schema change.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 20)
    private TransactionType type;

    @Column(nullable = false)
    private LocalDateTime dateTime;

    @ManyToOne(optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    /** The other side of a transfer; null for deposits, withdrawals and rows created before V2. */
    @Column(name = "counterparty_username")
    private String counterpartyUsername;

    /** The account balance right after this transaction; null for rows created before V2. */
    @Column(name = "balance_after", precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    public Transaction(BigDecimal amount, TransactionType type, LocalDateTime time, Account account) {
        this.amount = amount;
        this.type = type;
        this.dateTime = time;
        this.account = account;
    }

    @PrePersist
    void assignReferenceIfMissing() {
        if (referenceId == null) {
            referenceId = UUID.randomUUID().toString();
        }
    }
}
