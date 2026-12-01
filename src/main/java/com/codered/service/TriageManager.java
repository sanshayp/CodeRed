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

    public synchronized void enqueuePatient(Patient patient) {
        triageQueue.offer(patient);
    }

    public synchronized void removePatient(Patient patient) {
        triageQueue.remove(patient);
    }

    public synchronized Patient pollNextPatient() {
        return triageQueue.poll();
    }

    public synchronized List<Patient> getQueueSnapshot() {
        List<Patient> patients = new ArrayList<>(triageQueue);
        patients.sort(triageQueue.comparator());
        return patients;
    }

    public synchronized boolean hasPatients() {
        return !triageQueue.isEmpty();
    }

    public synchronized int getQueueSize() {
        return triageQueue.size();
    }
}
