package com.codered.service;

import com.codered.model.Patient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public class TriageManager {
    private final PriorityQueue<Patient> triageQueue = new PriorityQueue<>(
            Comparator.comparingInt((Patient patient) -> patient.getEmergencyLevel().getPriorityRank())
                    .thenComparingLong(Patient::getArrivalTimeMillis)
                    .thenComparingLong(Patient::getArrivalSequence)
    );

    public void enqueuePatient(Patient patient) {
        triageQueue.offer(patient);
    }

    public void removePatient(Patient patient) {
        triageQueue.remove(patient);
    }

    public Patient pollNextPatient() {
        return triageQueue.poll();
    }

    public List<Patient> getQueueSnapshot() {
        List<Patient> patients = new ArrayList<>(triageQueue);
        patients.sort(triageQueue.comparator());
        return patients;
    }

    public boolean hasPatients() {
        return !triageQueue.isEmpty();
    }

    public int getQueueSize() {
        return triageQueue.size();
    }
}
