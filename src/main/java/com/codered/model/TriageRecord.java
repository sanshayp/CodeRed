package com.codered.model;

import com.codered.enums.EmergencyLevel;

import java.time.LocalDateTime;

public class TriageRecord {
    private final String patientId;
    private final EmergencyLevel emergencyLevel;
    private final LocalDateTime triagedAt;

    public TriageRecord(String patientId, EmergencyLevel emergencyLevel) {
        this.patientId = patientId;
        this.emergencyLevel = emergencyLevel;
        this.triagedAt = LocalDateTime.now();
    }

    public String getPatientId() {
        return patientId;
    }

    public EmergencyLevel getEmergencyLevel() {
        return emergencyLevel;
    }

    public LocalDateTime getTriagedAt() {
        return triagedAt;
    }
}
