package com.codered.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Doctor {
    public static final int DEFAULT_MAX_CAPACITY = 3;

    private final String doctorId;
    private String name;
    private String specialization;
    private boolean available;
    private boolean onDuty;
    private int maxCapacity;
    private final List<String> assignedPatientIds = new ArrayList<>();

    public Doctor(String doctorId, String name, String specialization) {
        this(doctorId, name, specialization, DEFAULT_MAX_CAPACITY);
    }

    public Doctor(String doctorId, String name, String specialization, int maxCapacity) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("Doctor maximum capacity must be at least 1.");
        }
        this.doctorId = doctorId;
        this.name = name;
        this.specialization = specialization;
        this.available = true;
        this.onDuty = true;
        this.maxCapacity = maxCapacity;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSpecialization() {
        return specialization;
    }

    public void setSpecialization(String specialization) {
        this.specialization = specialization;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public boolean isOnDuty() {
        return onDuty;
    }

    public void setOnDuty(boolean onDuty) {
        this.onDuty = onDuty;
        if (!onDuty) {
            this.available = false;
        } else if (assignedPatientIds.isEmpty()) {
            this.available = true;
        }
    }

    public int getMaxCapacity() {
        return maxCapacity;
    }

    public void setMaxCapacity(int maxCapacity) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("Doctor maximum capacity must be at least 1.");
        }
        if (maxCapacity < assignedPatientIds.size()) {
            throw new IllegalArgumentException(
                    "Maximum capacity cannot be less than current active workload (" + assignedPatientIds.size() + ").");
        }
        this.maxCapacity = maxCapacity;
    }

    public List<String> getAssignedPatientIds() {
        return Collections.unmodifiableList(new ArrayList<>(assignedPatientIds));
    }

    public int getActivePatientCount() {
        return assignedPatientIds.size();
    }

    public int getRemainingCapacity() {
        return Math.max(0, maxCapacity - assignedPatientIds.size());
    }

    public boolean hasRemainingCapacity() {
        return onDuty && getRemainingCapacity() > 0;
    }

    public void assignPatient(String patientId) {
        if (patientId != null && !patientId.isBlank() && !assignedPatientIds.contains(patientId)) {
            assignedPatientIds.add(patientId);
        }
    }

    public void releasePatient(String patientId) {
        if (patientId != null) {
            assignedPatientIds.removeIf(id -> id.equalsIgnoreCase(patientId));
        }
    }

    public void replaceAssignedPatients(List<String> patientIds) {
        assignedPatientIds.clear();
        if (patientIds != null) {
            for (String patientId : patientIds) {
                assignPatient(patientId);
            }
        }
    }

    @Override
    public String toString() {
        return "Doctor{" +
                "doctorId='" + doctorId + '\'' +
                ", name='" + name + '\'' +
                ", specialization='" + specialization + '\'' +
                ", available=" + available +
                ", onDuty=" + onDuty +
                ", activePatients=" + assignedPatientIds.size() +
                ", maxCapacity=" + maxCapacity +
                '}';
    }
}
