package com.codered.model;

import java.time.LocalDateTime;

public class MedicalRecord {
    private final String recordId;
    private final String patientId;
    private final String doctorId;
    private String diagnosis;
    private String notes;
    private final LocalDateTime createdAt;

    public MedicalRecord(String recordId, String patientId, String doctorId, String diagnosis, String notes) {
        this.recordId = recordId;
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.diagnosis = diagnosis;
        this.notes = notes;
        this.createdAt = LocalDateTime.now();
    }

    public String getRecordId() {
        return recordId;
    }

    public String getPatientId() {
        return patientId;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public String getDiagnosis() {
        return diagnosis;
    }

    public void setDiagnosis(String diagnosis) {
        this.diagnosis = diagnosis;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
