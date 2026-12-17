package com.codered;

import com.codered.analytics.HospitalAnalytics;
import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.enums.SlaState;
import com.codered.model.Doctor;
import com.codered.model.MedicalRecord;
import com.codered.model.Patient;
import com.codered.model.TriageRecord;
import com.codered.model.VitalSignRecord;
import com.codered.service.HospitalService;
import com.codered.service.WaitTimeSlaMonitor;
import com.codered.ui.ConsoleMenu;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeatureIntegrationTest {

    @Test
    void scenarioA_normalPatientWorkflowAcrossEncountersVitalsDoctorAllocationSlaAndHistory() {
        AtomicReference<Instant> clockRef = new AtomicReference<>(Instant.parse("2026-12-17T08:00:00Z"));
        HospitalService service = new HospitalService(inMemoryConnectionManager(), mutableClock(clockRef));

        Patient patient = service.registerPatient(
                "Integration Patient A", 35, Gender.FEMALE, "555-0201",
                "Chest tightness and fatigue", EmergencyLevel.URGENT);

        LocalDateTime t0 = LocalDateTime.ofInstant(clockRef.get(), ZoneId.systemDefault());
        service.addClinicalEncounter(patient.getPatientId(), "D-103", "Initial chest pain evaluation",
                "ECG baseline normal", "Observation", "Aspirin 81mg", null, t0.plusMinutes(5));
        service.recordVitals(patient.getPatientId(), 84, 122, 78, 36.9, 98, 16, t0.plusMinutes(5));
        service.recordVitals(patient.getPatientId(), 92, 128, 82, 37.1, 97, 18, t0.plusMinutes(25));

        clockRef.set(clockRef.get().plus(Duration.ofMinutes(25)));

        HospitalService.DoctorRecommendation rec = service.recommendDoctor(patient.getPatientId()).orElseThrow();
        assertEquals("Cardiology", rec.requiredSpecialization());
        assertEquals("D-103", rec.doctor().getDoctorId());
        service.allocateDoctor(patient.getPatientId(), rec.doctor().getDoctorId());

        Doctor d103 = service.getDoctors().stream().filter(d -> "D-103".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(1, d103.getActivePatientCount());
        assertEquals(2, d103.getRemainingCapacity());

        // 25m out of 30m URGENT SLA = 83.3% -> APPROACHING
        WaitTimeSlaMonitor.PatientSlaStatus sla = service.evaluatePatientSla(patient);
        assertEquals(SlaState.APPROACHING, sla.state());

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream prev = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(service, new Scanner(String.join("\n", "11", "1", patient.getPatientId(), "0", "0", ""))).start();
        } finally {
            System.setOut(prev);
        }
        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("Integration Patient A"));
        assertTrue(console.contains("Initial chest pain evaluation"));
        assertTrue(console.contains("Aspirin 81mg"));
        assertTrue(console.contains("Assigned Doctor: D-103"));
    }

    @Test
    void scenarioB_patientConditionWorsensPreservesClockHistoryAndRecalculatesSla() {
        AtomicReference<Instant> clockRef = new AtomicReference<>(Instant.parse("2026-12-17T08:00:00Z"));
        HospitalService service = new HospitalService(inMemoryConnectionManager(), mutableClock(clockRef));

        Patient urgentPeer = service.registerPatient(
                "Peer Urgent", 45, Gender.MALE, "", "Sprained wrist", EmergencyLevel.URGENT);
        clockRef.set(clockRef.get().plus(Duration.ofMinutes(1)));
        Patient worsening = service.registerPatient(
                "Worsening Patient", 52, Gender.FEMALE, "", "Mild cough", EmergencyLevel.NORMAL);
        long originalArrival = worsening.getArrivalTimeMillis();

        // Advance 40 minutes -> worsening is NORMAL (120m SLA -> NORMAL), peer is URGENT (41m > 30m -> BREACHED)
        clockRef.set(clockRef.get().plus(Duration.ofMinutes(40)));
        assertEquals(SlaState.NORMAL, service.evaluatePatientSla(worsening).state());
        assertEquals("Peer Urgent", service.getTriageQueue().get(0).getName());

        // Reassess worsening NORMAL -> CRITICAL (5m SLA)
        service.reassessTriage(
                worsening.getPatientId(),
                EmergencyLevel.CRITICAL,
                "Acute hypoxia and respiratory distress",
                "D-101",
                LocalDateTime.ofInstant(clockRef.get(), ZoneId.systemDefault()));

        Patient updated = service.getPatients().stream()
                .filter(p -> p.getPatientId().equals(worsening.getPatientId()))
                .findFirst().orElseThrow();
        assertEquals(EmergencyLevel.CRITICAL, updated.getEmergencyLevel());
        assertEquals(EmergencyLevel.NORMAL, service.getInitialTriageSeverity(updated));
        assertEquals(originalArrival, updated.getArrivalTimeMillis());

        WaitTimeSlaMonitor.PatientSlaStatus sla = service.evaluatePatientSla(updated);
        assertEquals(Duration.ofMinutes(5), sla.threshold());
        assertEquals(40, sla.elapsed().toMinutes());
        assertEquals(SlaState.BREACHED, sla.state());

        // Priority Queue now ranks worsening CRITICAL patient ahead of URGENT peer
        assertEquals("Worsening Patient", service.getTriageQueue().get(0).getName());
        List<TriageRecord> history = service.getTriageHistory(worsening.getPatientId());
        assertEquals(2, history.size());
        assertEquals(EmergencyLevel.NORMAL, history.get(1).getPreviousSeverity());
        assertEquals(EmergencyLevel.CRITICAL, history.get(1).getNewSeverity());
        assertEquals("Acute hypoxia and respiratory distress", history.get(1).getReason());
    }

    @Test
    void scenarioC_doctorCapacityReachedExcludesFullDoctorAndRecommendsAlternative() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        service.setDoctorMaxCapacity("D-101", 2);
        service.addDoctor("D-104", "Dr. Secondary EM", "Emergency Medicine", 2);

        Patient p1 = service.registerPatient("EM One", 21, Gender.MALE, "", "Fever", EmergencyLevel.NORMAL);
        Patient p2 = service.registerPatient("EM Two", 22, Gender.FEMALE, "", "Cough", EmergencyLevel.NORMAL);
        Patient p3 = service.registerPatient("EM Three", 23, Gender.OTHER, "", "Sore throat", EmergencyLevel.NORMAL);

        // Allocate p1 -> D-101 (1/2), p2 -> D-104 (1/2), then p3 -> D-101 (2/2 FULL)
        assertEquals("D-101", service.recommendDoctor(p1.getPatientId()).orElseThrow().doctor().getDoctorId());
        service.allocateDoctor(p1.getPatientId(), "D-101");

        assertEquals("D-104", service.recommendDoctor(p2.getPatientId()).orElseThrow().doctor().getDoctorId());
        service.allocateDoctor(p2.getPatientId(), "D-104");

        // Both at 1/2 -> tie-break picks D-101, bringing D-101 to 2/2 (FULL)
        assertEquals("D-101", service.recommendDoctor(p3.getPatientId()).orElseThrow().doctor().getDoctorId());
        service.allocateDoctor(p3.getPatientId(), "D-101");

        Patient p4 = service.registerPatient("EM Four", 24, Gender.FEMALE, "", "Flu", EmergencyLevel.NORMAL);
        HospitalService.DoctorRecommendation rec4 = service.recommendDoctor(p4.getPatientId()).orElseThrow();
        // Full D-101 must be excluded and D-104 recommended
        assertTrue(rec4.eligibleCandidates().stream().noneMatch(d -> "D-101".equals(d.getDoctorId())));
        assertEquals("D-104", rec4.doctor().getDoctorId());
        Doctor d101 = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(2, d101.getActivePatientCount());
        assertEquals(0, d101.getRemainingCapacity());
    }

    @Test
    void scenarioD_patientDischargeReleasesDoctorAndBedExcludesFromWaitingAndPreservesHistory() throws InterruptedException {
        AtomicReference<Instant> clockRef = new AtomicReference<>(Instant.parse("2026-12-17T08:00:00Z"));
        HospitalService service = new HospitalService(inMemoryConnectionManager(), mutableClock(clockRef));

        Patient patient = service.registerPatient(
                "Discharge Flow", 48, Gender.MALE, "555-0301", "Fever and chills", EmergencyLevel.URGENT);
        service.recordVitals(patient.getPatientId(), 96, 130, 82, 38.4, 96, 20);
        service.addClinicalEncounter(patient.getPatientId(), "D-101", "Bacterial pneumonia",
                "Right lower lobe crackles", "IV antibiotics", "Ceftriaxone 1g IV", "Complete oral course");

        clockRef.set(clockRef.get().plus(Duration.ofMinutes(15)));
        service.admitPatient(patient.getPatientId(), "D-101", "B-201");

        Doctor busyD101 = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(1, busyD101.getActivePatientCount());

        clockRef.set(clockRef.get().plus(Duration.ofHours(2)));
        service.dischargePatient(patient.getPatientId());

        Doctor releasedD101 = service.getDoctors().stream().filter(d -> "D-101".equals(d.getDoctorId())).findFirst().orElseThrow();
        assertEquals(0, releasedD101.getActivePatientCount());
        assertEquals(3, releasedD101.getRemainingCapacity());
        assertTrue(releasedD101.isAvailable());
        assertEquals(BedStatus.AVAILABLE,
                service.getBeds().stream().filter(b -> "B-201".equals(b.getBedId())).findFirst().orElseThrow().getStatus());

        // Excluded from waiting queue and current SLA waiting stats
        assertTrue(service.getTriageQueue().isEmpty());
        assertEquals(0, service.getSlaSummary().waitingCount());
        HospitalAnalytics.Overview analytics = service.getAnalytics();
        assertEquals(0, analytics.getWaitingPatients());
        assertEquals(1, analytics.getTotalDischarges());
        assertEquals(1, analytics.getHistoricalAdmittedCount());

        // Historical clinical records, vitals, and triage history preserved
        List<MedicalRecord> encounters = service.getClinicalEncounters(patient.getPatientId());
        List<VitalSignRecord> vitals = service.getVitalsHistory(patient.getPatientId());
        List<TriageRecord> triage = service.getTriageHistory(patient.getPatientId());
        assertEquals(1, encounters.size());
        assertEquals(1, vitals.size());
        assertEquals(1, triage.size());
    }

    @Test
    void scenarioE_productionStartupStartsEmptyAndTestFixturesRemainIsolated() {
        HospitalService live = new HospitalService(inMemoryConnectionManager());
        assertTrue(live.getPatients().isEmpty());
        assertEquals(3, live.getDoctors().size());
        assertEquals(4, live.getBeds().size());

        // Normal production menu starts with 0 waiting patients, has no Load Sample Data option, and rejects 15
        String normalInput = String.join("\n", "15", "0", "");
        ByteArrayOutputStream normalOutput = new ByteArrayOutputStream();
        PrintStream prev = System.out;
        try {
            System.setOut(new PrintStream(normalOutput, true, StandardCharsets.UTF_8));
            new ConsoleMenu(live, new Scanner(normalInput)).start();
        } finally {
            System.setOut(prev);
        }
        String normalConsole = normalOutput.toString(StandardCharsets.UTF_8);
        assertTrue(normalConsole.contains("SLA MONITOR: Waiting: 0 | Approaching: 0 | Breached: 0 | Critical Waiting: 0"));
        assertTrue(normalConsole.contains("whole number from 0 to 9"));
        assertFalse(normalConsole.contains("Load Sample Data"));
        assertFalse(normalConsole.contains("SAMPLE DATA SANDBOX"));
        assertTrue(live.getPatients().isEmpty());

        // Isolated test fixture remains separate from live service and does not duplicate records
        live.registerPatient("Live Production Patient", 60, Gender.FEMALE, "", "Syncope", EmergencyLevel.CRITICAL);
        HospitalService fixture = SampleDataInitializer.createIsolatedSampleService();
        assertEquals(5, fixture.getPatients().size());
        assertEquals(5, fixture.getDoctors().size());
        assertFalse(SampleDataInitializer.load(fixture));
        assertEquals(5, fixture.getPatients().size());
        assertEquals(1, live.getPatients().size());
        assertEquals("Live Production Patient", live.getPatients().get(0).getName());
    }

    private Clock mutableClock(AtomicReference<Instant> ref) {
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.systemDefault();
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return ref.get();
            }
        };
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
