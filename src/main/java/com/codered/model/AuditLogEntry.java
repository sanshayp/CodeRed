package com.codered.model;

import java.time.LocalDateTime;

public record AuditLogEntry(
        long id,
        String action,
        String patientId,
        String patientName,
        String doctorId,
        String bedId,
        LocalDateTime occurredAt
) {
}
