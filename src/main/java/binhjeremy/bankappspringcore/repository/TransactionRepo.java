package binhjeremy.bankappspringcore.repository;

import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.models.DTO.response.TransactionResponse;
import binhjeremy.bankappspringcore.models.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import java.util.List;

public interface TransactionRepo extends JpaRepository<Transaction, Long> {
    List<Transaction> findByAccountId(Long accountId);
    Page<Transaction> findByAccountUsernameOrderByDateTimeDesc(String username, Pageable pageable);

    Optional<Transaction> findByReferenceIdAndType(String referenceId, TransactionType type);

    /** Total of one transaction type for an account since a point in time (0 when there is none). */
    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM Transaction t "
            + "WHERE t.account = :account AND t.type = :type AND t.dateTime >= :since")
    BigDecimal sumAmountSince(@Param("account") Account account,
                              @Param("type") TransactionType type,
                              @Param("since") LocalDateTime since);
}
