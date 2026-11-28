package com.codered;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.exception.BedUnavailableException;
import com.codered.exception.DoctorUnavailableException;
import com.codered.model.Admission;
import com.codered.model.Bed;
import com.codered.model.Doctor;
import com.codered.model.Patient;
import com.codered.service.HospitalService;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HospitalServiceTest {
    @Test
    void admissionUsesSelectedBedPreventsDuplicatesAndDischargeReleasesResources() throws InterruptedException {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient patient = service.registerPatient(
                "Test Patient", 30, Gender.OTHER, "", "Test symptoms", EmergencyLevel.CRITICAL);
        Doctor doctor = service.getDoctors().get(0);
        Bed selectedBed = service.getBeds().stream()
                .filter(bed -> bed.getBedId().equals("B-203"))
                .findFirst()
                .orElseThrow();

        Admission admission = service.admitPatient(
                patient.getPatientId(), doctor.getDoctorId(), selectedBed.getBedId());

        assertEquals(selectedBed.getBedId(), admission.getBedId());
        assertEquals(BedStatus.OCCUPIED, selectedBed.getStatus());
        assertEquals(patient.getPatientId(), selectedBed.getPatientId());
        assertFalse(doctor.isAvailable());
        assertThrows(IllegalStateException.class, () -> service.admitPatient(
                patient.getPatientId(), doctor.getDoctorId(), "B-201"));
        Patient secondPatient = service.registerPatient(
                "Second Patient", 40, Gender.MALE, "", "Pain", EmergencyLevel.NORMAL);
        assertThrows(DoctorUnavailableException.class, () -> service.admitPatient(
                secondPatient.getPatientId(), doctor.getDoctorId(), "B-202"));
        assertThrows(BedUnavailableException.class, () -> service.admitPatient(
                secondPatient.getPatientId(),
                service.getDoctors().get(1).getDoctorId(),
                selectedBed.getBedId()));

        service.dischargePatient(patient.getPatientId());

        assertTrue(doctor.isAvailable());
        assertEquals(BedStatus.AVAILABLE, selectedBed.getStatus());
        assertEquals(null, selectedBed.getPatientId());
        assertTrue(service.getActiveAdmissions().isEmpty());
        assertEquals(List.of("ADMISSION", "DISCHARGE"),
                service.getAuditLog().stream().map(entry -> entry.action()).sorted().toList());
    }

    private DatabaseConnectionManager inMemoryConnectionManager() {
        return new DatabaseConnectionManager() {
            @Override
            public Connection getConnection() {
                return null;
            }
        };
    }
}
