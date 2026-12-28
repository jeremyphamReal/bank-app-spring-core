package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditLog;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.repository.AuditLogRepo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {
    @Mock
    private AuditLogRepo auditLogRepo;

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordsClientAddressAndUserAgentDuringARequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.7");
        request.addHeader("User-Agent", "a".repeat(300));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        new AuditService(auditLogRepo).record(AuditEventType.TRANSFER, "alice", AuditOutcome.SUCCESS, "d".repeat(600));

        AuditLog entry = savedEntry();
        assertEquals(AuditEventType.TRANSFER, entry.getEventType());
        assertEquals("alice", entry.getUsername());
        assertEquals(AuditOutcome.SUCCESS, entry.getOutcome());
        assertEquals("203.0.113.7", entry.getIpAddress());
        assertEquals(255, entry.getUserAgent().length());
        assertEquals(500, entry.getDetails().length());
        assertNotNull(entry.getCreatedAt());
    }

    @Test
    void recordsWithoutClientDetailsOutsideARequest() {
        new AuditService(auditLogRepo).recordIndependently(AuditEventType.LOGIN_FAILED, null, AuditOutcome.FAILURE, null);

        AuditLog entry = savedEntry();
        assertEquals(AuditOutcome.FAILURE, entry.getOutcome());
        assertNull(entry.getUsername());
        assertNull(entry.getIpAddress());
        assertNull(entry.getUserAgent());
        assertNull(entry.getDetails());
    }

    private AuditLog savedEntry() {
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepo).save(captor.capture());
        return captor.getValue();
    }
}
