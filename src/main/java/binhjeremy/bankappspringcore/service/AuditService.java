package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditLog;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.repository.AuditLogRepo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

@Service
public class AuditService {
    private final AuditLogRepo auditLogRepo;

    public AuditService(AuditLogRepo auditLogRepo) {
        this.auditLogRepo = auditLogRepo;
    }

    /**
     * Joins the caller's transaction: the entry is committed only if the audited action is.
     * Use for successful actions.
     */
    @Transactional
    public void record(AuditEventType eventType, String username, AuditOutcome outcome, String details) {
        auditLogRepo.save(buildEntry(eventType, username, outcome, details));
    }

    /**
     * Commits in its own transaction, so the entry survives even when the caller's transaction
     * rolls back. Use for rejected actions (the rejection itself is what must be kept).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(AuditEventType eventType, String username, AuditOutcome outcome, String details) {
        auditLogRepo.save(buildEntry(eventType, username, outcome, details));
    }

    private AuditLog buildEntry(AuditEventType eventType, String username, AuditOutcome outcome, String details) {
        AuditLog entry = new AuditLog();
        entry.setEventType(eventType);
        entry.setUsername(truncate(username, 255));
        entry.setOutcome(outcome);
        entry.setDetails(truncate(details, 500));
        entry.setCreatedAt(LocalDateTime.now());
        // Outside an HTTP request (e.g. a scheduled job) there is no client to record.
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            // Behind a reverse proxy this is the proxy's address unless server.forward-headers-strategy is set.
            entry.setIpAddress(truncate(request.getRemoteAddr(), 45));
            entry.setUserAgent(truncate(request.getHeader("User-Agent"), 255));
        }
        return entry;
    }

    private static String truncate(String value, int maxLength) {
        return value == null || value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
