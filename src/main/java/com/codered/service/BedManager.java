package com.codered.service;

import com.codered.enums.BedStatus;
import com.codered.exception.BedUnavailableException;
import com.codered.model.Bed;
import com.codered.model.Patient;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BedManager {
    private final List<Bed> beds = new ArrayList<>();

    public synchronized void addBed(Bed bed) {
        beds.add(bed);
        notifyAll();
    }

    public synchronized List<Bed> getBeds() {
        return new ArrayList<>(beds);
    }

    public synchronized Bed allocateBed(Patient patient) throws InterruptedException {
        while (beds.stream().noneMatch(Bed::isAvailable)) {
            wait();
        }

        Optional<Bed> optionalBed = beds.stream()
                .filter(Bed::isAvailable)
                .findFirst();

        if (optionalBed.isEmpty()) {
            throw new BedUnavailableException("No available beds at the moment.");
        }

        Bed bed = optionalBed.get();
        bed.setStatus(BedStatus.OCCUPIED);
        bed.setPatientId(patient.getPatientId());
        patient.setAdmitted(true);
        notifyAll();
        return bed;
    }

    public synchronized Bed allocateBed(Patient patient, String bedId) {
        Bed bed = findBedById(bedId);
        if (bed == null || !bed.isAvailable()) {
            throw new BedUnavailableException("Bed not available: " + bedId);
        }

        bed.setStatus(BedStatus.OCCUPIED);
        bed.setPatientId(patient.getPatientId());
        patient.setAdmitted(true);
        notifyAll();
        return bed;
    }

    public synchronized void releaseBed(String bedId) throws InterruptedException {
        Bed bed = beds.stream()
                .filter(current -> current.getBedId().equals(bedId))
                .findFirst()
                .orElseThrow(() -> new BedUnavailableException("Bed not found: " + bedId));

        bed.setStatus(BedStatus.CLEANING);
        bed.setPatientId(null);
        notifyAll();

        wait(500);

        bed.setStatus(BedStatus.AVAILABLE);
        notifyAll();
    }

    public synchronized Bed findBedById(String bedId) {
        return beds.stream()
                .filter(bed -> bed.getBedId().equals(bedId))
                .findFirst()
                .orElse(null);
    }
}
