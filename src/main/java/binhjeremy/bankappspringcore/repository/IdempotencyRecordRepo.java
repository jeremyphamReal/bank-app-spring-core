package binhjeremy.bankappspringcore.repository;

import binhjeremy.bankappspringcore.models.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyRecordRepo extends JpaRepository<IdempotencyRecord, Long> {
    Optional<IdempotencyRecord> findByAccountIdAndIdempotencyKey(Long accountId, String idempotencyKey);
}
