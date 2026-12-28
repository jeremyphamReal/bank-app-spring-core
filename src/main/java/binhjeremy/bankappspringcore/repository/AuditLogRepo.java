package binhjeremy.bankappspringcore.repository;

import binhjeremy.bankappspringcore.models.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepo extends JpaRepository<AuditLog, Long> {
    List<AuditLog> findByUsernameOrderByIdAsc(String username);
}
