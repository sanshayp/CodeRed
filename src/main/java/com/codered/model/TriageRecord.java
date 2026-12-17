package com.codered.model;

import com.codered.enums.EmergencyLevel;

import java.time.LocalDateTime;

public class TriageRecord {
    private final String triageRecordId;
    private final String patientId;
    private final EmergencyLevel previousSeverity;
    private final EmergencyLevel emergencyLevel;
    private final String reason;
    private final String staffId;
    private final LocalDateTime triagedAt;

    public TriageRecord(String patientId, EmergencyLevel emergencyLevel) {
        this(null, patientId, null, emergencyLevel, "Initial triage assessment", null, LocalDateTime.now());
    }

    public TriageRecord(String triageRecordId, String patientId, EmergencyLevel previousSeverity,
                        EmergencyLevel emergencyLevel, String reason, String staffId, LocalDateTime triagedAt) {
        this.triageRecordId = triageRecordId;
        this.patientId = patientId;
        this.previousSeverity = previousSeverity;
        this.emergencyLevel = emergencyLevel;
        this.reason = reason;
        this.staffId = staffId;
        this.triagedAt = triagedAt != null ? triagedAt : LocalDateTime.now();
    }

    public String getTriageRecordId() {
        return triageRecordId;
    }

    public String getPatientId() {
        return patientId;
    }

    public EmergencyLevel getPreviousSeverity() {
        return previousSeverity;
    }

    public EmergencyLevel getEmergencyLevel() {
        return emergencyLevel;
    }

    public EmergencyLevel getNewSeverity() {
        return emergencyLevel;
    }

    public String getReason() {
        return reason;
    }

    public String getStaffId() {
        return staffId;
    }

    public boolean isReassessment() {
        return previousSeverity != null;
    }

    public LocalDateTime getTriagedAt() {
        return triagedAt;
    }
}
