package com.codered.model;

import java.time.LocalDateTime;

public class MedicalRecord {
    private final String recordId;
    private final String patientId;
    private final String doctorId;
    private String diagnosis;
    private String notes;
    private String treatment;
    private String medications;
    private String dischargeInstructions;
    private final LocalDateTime createdAt;

    public MedicalRecord(String recordId, String patientId, String doctorId, String diagnosis, String notes) {
        this(recordId, patientId, doctorId, diagnosis, notes, null, null, null, LocalDateTime.now());
    }

    public MedicalRecord(String recordId, String patientId, String doctorId, String diagnosis, String notes,
                         String treatment, String medications, String dischargeInstructions) {
        this(recordId, patientId, doctorId, diagnosis, notes, treatment, medications, dischargeInstructions,
                LocalDateTime.now());
    }

    public MedicalRecord(String recordId, String patientId, String doctorId, String diagnosis, String notes,
                         String treatment, String medications, String dischargeInstructions,
                         LocalDateTime createdAt) {
        this.recordId = recordId;
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.diagnosis = diagnosis;
        this.notes = notes;
        this.treatment = treatment;
        this.medications = medications;
        this.dischargeInstructions = dischargeInstructions;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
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

    public String getTreatment() {
        return treatment;
    }

    public void setTreatment(String treatment) {
        this.treatment = treatment;
    }

    public String getMedications() {
        return medications;
    }

    public void setMedications(String medications) {
        this.medications = medications;
    }

    public String getDischargeInstructions() {
        return dischargeInstructions;
    }

    public void setDischargeInstructions(String dischargeInstructions) {
        this.dischargeInstructions = dischargeInstructions;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
