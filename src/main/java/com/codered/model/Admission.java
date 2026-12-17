package com.codered.model;

import com.codered.enums.EmergencyLevel;

import java.time.LocalDateTime;

public class Admission {
    private final String admissionId;
    private final String patientId;
    private final String doctorId;
    private final String bedId;
    private final EmergencyLevel emergencyLevel;
    private final LocalDateTime admittedAt;
    private LocalDateTime dischargedAt;
    private boolean active;

    public Admission(String admissionId, String patientId, String doctorId, String bedId, EmergencyLevel emergencyLevel) {
        this(admissionId, patientId, doctorId, bedId, emergencyLevel, LocalDateTime.now());
    }

    public Admission(String admissionId, String patientId, String doctorId, String bedId,
                     EmergencyLevel emergencyLevel, LocalDateTime admittedAt) {
        this.admissionId = admissionId;
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.bedId = bedId;
        this.emergencyLevel = emergencyLevel;
        this.admittedAt = admittedAt != null ? admittedAt : LocalDateTime.now();
        this.active = true;
    }

    public String getAdmissionId() {
        return admissionId;
    }

    public String getPatientId() {
        return patientId;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public String getBedId() {
        return bedId;
    }

    public EmergencyLevel getEmergencyLevel() {
        return emergencyLevel;
    }

    public LocalDateTime getAdmittedAt() {
        return admittedAt;
    }

    public LocalDateTime getDischargedAt() {
        return dischargedAt;
    }

    public void setDischargedAt(LocalDateTime dischargedAt) {
        this.dischargedAt = dischargedAt;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public String toString() {
        return "Admission{" +
                "admissionId='" + admissionId + '\'' +
                ", patientId='" + patientId + '\'' +
                ", doctorId='" + doctorId + '\'' +
                ", bedId='" + bedId + '\'' +
                ", emergencyLevel=" + emergencyLevel +
                ", admittedAt=" + admittedAt +
                ", dischargedAt=" + dischargedAt +
                '}';
    }
}
