package com.codered.service;

import com.codered.model.Patient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public class TriageManager {
    public static final Comparator<Patient> TRIAGE_ORDER = Comparator
            .comparingInt((Patient patient) -> patient.getEmergencyLevel().getPriorityRank())
            .thenComparingLong(Patient::getArrivalTimeMillis)
            .thenComparingLong(Patient::getArrivalSequence);

    private final PriorityQueue<Patient> triageQueue = new PriorityQueue<>(TRIAGE_ORDER);

    public synchronized void enqueuePatient(Patient patient) {
        if (patient == null) {
            return;
        }
        triageQueue.removeIf(existing -> existing.getPatientId().equals(patient.getPatientId()));
        triageQueue.offer(patient);
    }

    public synchronized void updatePatientPriority(Patient patient) {
        if (patient == null) {
            return;
        }
        triageQueue.removeIf(existing -> existing.getPatientId().equals(patient.getPatientId()));
        if (!patient.isAdmitted()) {
            triageQueue.offer(patient);
        }
    }

    public synchronized void removePatient(String patientId) {
        if (patientId == null) {
            return;
        }
        triageQueue.removeIf(existing -> existing.getPatientId().equals(patientId));
    }

    public synchronized Patient pollNextPatient() {
        return triageQueue.poll();
    }

    public synchronized List<Patient> getQueueSnapshot() {
        List<Patient> patients = new ArrayList<>(triageQueue);
        patients.sort(TRIAGE_ORDER);
        return patients;
    }

    public synchronized boolean hasPatients() {
        return !triageQueue.isEmpty();
    }

    public synchronized int getQueueSize() {
        return triageQueue.size();
    }
}
