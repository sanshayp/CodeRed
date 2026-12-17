package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.exception.DoctorUnavailableException;
import com.codered.model.Doctor;
import com.codered.model.Patient;
import com.codered.service.HospitalService;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoctorAllocationTest {

    @Test
    void recommendsMatchingSpecializationLeastLoadedOnDutyAndRespectsTieBreaking() {
        HospitalService service = SampleDataInitializer.createIsolatedSampleService();

        // In sample data: D-101 & D-104 are Emergency Medicine (0/3); D-103 is Cardiology (0/3); D-105 is Cardiology (OFF-DUTY)
        Patient marcus = service.getPatients().stream()
                .filter(p -> p.getName().equals("Marcus Holloway"))
                .findFirst()
                .orElseThrow();

        Optional<HospitalService.DoctorRecommendation> cardioRec = service.recommendDoctor(marcus.getPatientId());
        assertTrue(cardioRec.isPresent());
        assertEquals("Cardiology", cardioRec.get().requiredSpecialization());
        assertEquals("D-103", cardioRec.get().doctor().getDoctorId());
        // Off-duty D-105 must be excluded from eligible candidates
        assertTrue(cardioRec.get().eligibleCandidates().stream().noneMatch(d -> "D-105".equals(d.getDoctorId())));

        // Tie-break between equally loaded Emergency Medicine doctors (D-101 vs D-104 -> D-101 first)
        Patient elena = service.getPatients().stream()
                .filter(p -> p.getName().equals("Elena Vance"))
                .findFirst()
                .orElseThrow();
        HospitalService.DoctorRecommendation firstEm = service.recommendDoctor(elena.getPatientId(), "Emergency Medicine")
                .orElseThrow();
        assertEquals("D-101", firstEm.doctor().getDoctorId());

        // Allocate Elena to D-101 -> D-101 workload becomes 1/3, D-104 remains 0/3
        service.allocateDoctor(elena.getPatientId(), "D-101");

        Patient hannah = service.getPatients().stream()
                .filter(p -> p.getName().equals("Hannah Brooks"))
                .findFirst()
                .orElseThrow();
        HospitalService.DoctorRecommendation secondEm = service.recommendDoctor(hannah.getPatientId(), "Emergency Medicine")
                .orElseThrow();
        // Least-loaded eligible doctor (D-104 at 0/3) is now recommended
        assertEquals("D-104", secondEm.doctor().getDoctorId());
    }

    @Test
    void fullCapacityAndOffDutyDoctorsAreExcludedAndDuplicateAllocationsPrevented() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        service.setDoctorMaxCapacity("D-101", 2);
        service.addDoctor("D-104", "Dr. Offline EM", "Emergency Medicine", 2);
        service.setDoctorOnDuty("D-104", false);

        Patient p1 = service.registerPatient("Pat One", 30, Gender.FEMALE, "", "Fever", EmergencyLevel.NORMAL);
        Patient p2 = service.registerPatient("Pat Two", 31, Gender.MALE, "", "Cough", EmergencyLevel.NORMAL);
        Patient p3 = service.registerPatient("Pat Three", 32, Gender.OTHER, "", "Headache", EmergencyLevel.NORMAL);

        service.allocateDoctor(p1.getPatientId(), "D-101");
        // Duplicate allocation for same patient must fail
        assertThrows(IllegalStateException.class, () -> service.allocateDoctor(p1.getPatientId(), "D-101"));
        // Off-duty doctor cannot receive allocation
        assertThrows(DoctorUnavailableException.class, () -> service.allocateDoctor(p2.getPatientId(), "D-104"));

        service.allocateDoctor(p2.getPatientId(), "D-101");
        Doctor d101 = service.getDoctors().stream()
                .filter(d -> d.getDoctorId().equals("D-101"))
                .findFirst()
                .orElseThrow();
        assertEquals(2, d101.getActivePatientCount());
        assertEquals(0, d101.getRemainingCapacity());

        // Full capacity doctor cannot receive allocation
        assertThrows(DoctorUnavailableException.class, () -> service.allocateDoctor(p3.getPatientId(), "D-101"));

        // No eligible Emergency Medicine doctor left (D-101 is full, D-104 is off-duty)
        assertTrue(service.recommendDoctor(p3.getPatientId(), "Emergency Medicine").isEmpty());
    }

    @Test
    void workloadIncreasesOnAllocationAndDecreasesOnReleaseAndDischarge() throws InterruptedException {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient p1 = service.registerPatient("Alice", 25, Gender.FEMALE, "", "Chest pain", EmergencyLevel.URGENT);
        Patient p2 = service.registerPatient("Bob", 40, Gender.MALE, "", "Asthma", EmergencyLevel.NORMAL);

        service.allocateDoctor(p1.getPatientId(), "D-103");
        Doctor d103 = service.getDoctors().stream().filter(d -> "D-103".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(1, d103.getActivePatientCount());
        assertEquals(2, d103.getRemainingCapacity());
        assertEquals(1, service.getPatientsAssignedToDoctor("D-103").size());
        assertEquals("Alice", service.getPatientsAssignedToDoctor("D-103").get(0).getName());

        // Release allocation for non-admitted patient
        service.releaseDoctorAllocation(p1.getPatientId());
        d103 = service.getDoctors().stream().filter(d -> "D-103".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(0, d103.getActivePatientCount());
        assertEquals(3, d103.getRemainingCapacity());
        assertTrue(service.getPatientsAssignedToDoctor("D-103").isEmpty());

        // Discharge also decreases doctor workload and restores eligibility
        service.admitPatient(p2.getPatientId(), "D-101", "B-201");
        Doctor d101Busy = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(1, d101Busy.getActivePatientCount());
        assertFalse(d101Busy.isAvailable());

        service.dischargePatient(p2.getPatientId());
        Doctor d101Free = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(0, d101Free.getActivePatientCount());
        assertEquals(3, d101Free.getRemainingCapacity());
        assertTrue(d101Free.isAvailable());
    }

    @Test
    void reassignmentReleasesPreviousAllocationAndPreservesOriginalIfTargetIneligible() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        service.addDoctor("D-104", "Dr. Backup EM", "Emergency Medicine", 2);
        service.addDoctor("D-105", "Dr. OffDuty EM", "Emergency Medicine", 2);
        service.setDoctorOnDuty("D-105", false);

        Patient p1 = service.registerPatient("Reassign Patient", 29, Gender.FEMALE, "", "Fever", EmergencyLevel.NORMAL);
        service.allocateDoctor(p1.getPatientId(), "D-101");

        // Attempting reassignment to an off-duty doctor fails without losing original D-101 allocation
        assertThrows(DoctorUnavailableException.class, () -> service.reassignDoctor(p1.getPatientId(), "D-105"));
        assertEquals("D-101", service.getPatients().get(0).getDoctorId());

        // Reassigning to eligible D-104 releases D-101 and updates both doctors' workloads
        service.reassignDoctor(p1.getPatientId(), "D-104");
        Doctor d101 = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        Doctor d104 = service.getDoctors().stream().filter(d -> "D-104".equals(d.getDoctorId())).findFirst().orElseThrow();

        assertEquals(0, d101.getActivePatientCount());
        assertEquals(3, d101.getRemainingCapacity());
        assertTrue(d101.isAvailable());
        assertEquals(1, d104.getActivePatientCount());
        assertEquals(1, d104.getRemainingCapacity());
        assertEquals("D-104", service.getPatients().get(0).getDoctorId());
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
