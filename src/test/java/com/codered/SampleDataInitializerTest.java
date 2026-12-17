package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.MedicalRecord;
import com.codered.model.Patient;
import com.codered.model.TriageRecord;
import com.codered.model.VitalSignRecord;
import com.codered.service.HospitalService;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SampleDataInitializerTest {

    @Test
    void isolatedSampleDatasetDemonstratesEncountersVitalsAndReassessmentsWithoutDuplicates() {
        HospitalService sampleService = SampleDataInitializer.createIsolatedSampleService();
        assertFalse(sampleService.isDatabaseConnected());

        List<Patient> patients = sampleService.getPatients();
        assertEquals(5, patients.size());

        // Second load call must be idempotent (no duplicate patients or records)
        assertFalse(SampleDataInitializer.load(sampleService));
        assertEquals(5, sampleService.getPatients().size());

        // Scenario A & C: Elena Vance (NORMAL -> URGENT, 2 encounters, 3 vitals, discharge instructions)
        Patient elena = patients.stream()
                .filter(p -> p.getName().equals("Elena Vance"))
                .findFirst()
                .orElseThrow();
        assertEquals(EmergencyLevel.NORMAL, sampleService.getInitialTriageSeverity(elena));
        assertEquals(EmergencyLevel.URGENT, elena.getEmergencyLevel());

        List<MedicalRecord> elenaEncounters = sampleService.getClinicalEncounters(elena.getPatientId());
        assertEquals(2, elenaEncounters.size());
        assertTrue(elenaEncounters.get(0).getCreatedAt().isBefore(elenaEncounters.get(1).getCreatedAt()));
        assertFalse(elenaEncounters.get(0).getDiagnosis().equals(elenaEncounters.get(1).getDiagnosis()));
        assertNotNull(elenaEncounters.get(1).getDischargeInstructions());

        List<VitalSignRecord> elenaVitals = sampleService.getVitalsHistory(elena.getPatientId());
        assertEquals(3, elenaVitals.size());
        assertTrue(elenaVitals.get(0).getRecordedAt().isBefore(elenaVitals.get(1).getRecordedAt()));
        assertTrue(elenaVitals.get(1).getRecordedAt().isBefore(elenaVitals.get(2).getRecordedAt()));

        List<TriageRecord> elenaTriage = sampleService.getTriageHistory(elena.getPatientId());
        assertEquals(2, elenaTriage.size());
        assertEquals(EmergencyLevel.NORMAL, elenaTriage.get(0).getNewSeverity());
        assertEquals(EmergencyLevel.NORMAL, elenaTriage.get(1).getPreviousSeverity());
        assertEquals(EmergencyLevel.URGENT, elenaTriage.get(1).getNewSeverity());
        assertFalse(elenaTriage.get(1).getReason().isBlank());

        // Multiple triage reassessments: Marcus Holloway (NORMAL -> URGENT -> CRITICAL)
        Patient marcus = patients.stream()
                .filter(p -> p.getName().equals("Marcus Holloway"))
                .findFirst()
                .orElseThrow();
        assertEquals(EmergencyLevel.NORMAL, sampleService.getInitialTriageSeverity(marcus));
        assertEquals(EmergencyLevel.CRITICAL, marcus.getEmergencyLevel());

        List<TriageRecord> marcusTriage = sampleService.getTriageHistory(marcus.getPatientId());
        assertEquals(3, marcusTriage.size());
        assertEquals(EmergencyLevel.URGENT, marcusTriage.get(1).getNewSeverity());
        assertEquals(EmergencyLevel.CRITICAL, marcusTriage.get(2).getNewSeverity());

        // Priority Queue reflects updated severities (Marcus CRITICAL #1, Priya CRITICAL #2, Elena URGENT #3)
        List<Patient> queue = sampleService.getTriageQueue();
        assertEquals(5, queue.size());
        assertEquals("Marcus Holloway", queue.get(0).getName());
        assertEquals("Priya Nair", queue.get(1).getName());
        assertEquals("Elena Vance", queue.get(2).getName());
        assertEquals("David Morales", queue.get(3).getName());
        assertEquals("Hannah Brooks", queue.get(4).getName());
        assertEquals("Marcus Holloway", sampleService.getPriorityQueueSnapshot().get(0).getName());
    }

    @Test
    void sampleDataDoesNotMixWithSeparateLiveServiceAndRejectsConnectedDatabase() {
        HospitalService liveService = new HospitalService(new DatabaseConnectionManager() {
            @Override
            public java.sql.Connection getConnection() {
                return null;
            }
        });
        liveService.registerPatient("Real Patient", 42, Gender.MALE, "555-9999", "Trauma", EmergencyLevel.URGENT);

        HospitalService sampleService = SampleDataInitializer.createIsolatedSampleService();
        assertEquals(1, liveService.getPatients().size());
        assertEquals("Real Patient", liveService.getPatients().get(0).getName());
        assertEquals(5, sampleService.getPatients().size());
        assertTrue(sampleService.getPatients().stream().noneMatch(p -> p.getName().equals("Real Patient")));

        HospitalService connectedMock = new HospitalService(new DatabaseConnectionManager() {
            @Override
            public java.sql.Connection getConnection() {
                return null;
            }

            @Override
            public synchronized boolean isConnected() {
                return true;
            }
        });
        assertThrows(IllegalStateException.class, () -> SampleDataInitializer.load(connectedMock));
    }
}
