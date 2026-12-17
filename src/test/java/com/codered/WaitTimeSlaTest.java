package com.codered;

import com.codered.analytics.HospitalAnalytics;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.enums.SlaState;
import com.codered.model.Patient;
import com.codered.service.HospitalService;
import com.codered.service.WaitTimeSlaMonitor;
import com.codered.ui.ConsoleMenu;
import com.codered.util.DatabaseConnectionManager;
import com.codered.util.SlaConfig;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaitTimeSlaTest {

    @Test
    void evaluatesNormalApproachingAndBreachedThresholdsAcrossAllSeverities() {
        Instant base = Instant.parse("2026-12-17T08:00:00Z");
        SlaConfig config = SlaConfig.defaultConfig();

        // NORMAL (120m threshold): 80% = 96m
        Patient normalPatient = patientWithWait("P-1", EmergencyLevel.NORMAL, base, 95);
        assertEquals(SlaState.NORMAL, WaitTimeSlaMonitor.evaluatePatient(normalPatient, config, base).state());

        Patient normalAt80 = patientWithWait("P-2", EmergencyLevel.NORMAL, base, 96);
        assertEquals(SlaState.APPROACHING, WaitTimeSlaMonitor.evaluatePatient(normalAt80, config, base).state());

        // URGENT (30m threshold): 80% = 24m, 100% = 30m
        Patient urgentBefore80 = patientWithWait("P-3", EmergencyLevel.URGENT, base, 23);
        assertEquals(SlaState.NORMAL, WaitTimeSlaMonitor.evaluatePatient(urgentBefore80, config, base).state());

        Patient urgentAt80 = patientWithWait("P-4", EmergencyLevel.URGENT, base, 24);
        assertEquals(SlaState.APPROACHING, WaitTimeSlaMonitor.evaluatePatient(urgentAt80, config, base).state());

        Patient urgentAt100 = patientWithWait("P-5", EmergencyLevel.URGENT, base, 30);
        assertEquals(SlaState.BREACHED, WaitTimeSlaMonitor.evaluatePatient(urgentAt100, config, base).state());

        // CRITICAL (5m threshold): 80% = 4m, 100% = 5m
        Patient criticalBelow80 = patientWithWait("P-6", EmergencyLevel.CRITICAL, base, 3);
        assertEquals(SlaState.NORMAL, WaitTimeSlaMonitor.evaluatePatient(criticalBelow80, config, base).state());

        Patient criticalAt80 = patientWithWait("P-7", EmergencyLevel.CRITICAL, base, 4);
        assertEquals(SlaState.APPROACHING, WaitTimeSlaMonitor.evaluatePatient(criticalAt80, config, base).state());

        Patient criticalOver100 = patientWithWait("P-8", EmergencyLevel.CRITICAL, base, 7);
        assertEquals(SlaState.BREACHED, WaitTimeSlaMonitor.evaluatePatient(criticalOver100, config, base).state());
    }

    @Test
    void waitingDurationDoesNotResetOnDashboardRefreshAndReassessmentUpdatesThresholdWithoutResettingClock() {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-17T08:00:00Z"));
        Clock clock = mutableClock(currentInstant);
        HospitalService service = new HospitalService(inMemoryConnectionManager(), clock);

        Patient patient = service.registerPatient(
                "Clara Test", 36, Gender.FEMALE, "555-0109", "Abdominal pain", EmergencyLevel.NORMAL);
        long originalArrival = patient.getArrivalTimeMillis();

        // Advance clock by 40 minutes
        currentInstant.set(currentInstant.get().plus(Duration.ofMinutes(40)));
        assertEquals(SlaState.NORMAL, service.evaluatePatientSla(patient).state());
        assertEquals(40, service.evaluatePatientSla(patient).elapsed().toMinutes());

        // Refresh dashboard/summary multiple times -> arrival timestamp and elapsed wait remain intact
        assertEquals(40, service.getSlaSummary().averageWaitingMinutes(), 0.01);
        assertEquals(originalArrival, service.getPatients().get(0).getArrivalTimeMillis());

        // Reassess NORMAL -> URGENT (30m SLA) after 40m -> original wait preserved -> immediately BREACHED
        service.reassessTriage(
                patient.getPatientId(), EmergencyLevel.URGENT, "Pain worsened acutely", "D-101",
                LocalDateTime.ofInstant(currentInstant.get(), ZoneId.systemDefault()));

        Patient reassessed = service.getPatients().get(0);
        assertEquals(originalArrival, reassessed.getArrivalTimeMillis());
        assertEquals(EmergencyLevel.URGENT, reassessed.getEmergencyLevel());

        WaitTimeSlaMonitor.PatientSlaStatus slaAfter = service.evaluatePatientSla(reassessed);
        assertEquals(Duration.ofMinutes(30), slaAfter.threshold());
        assertEquals(40, slaAfter.elapsed().toMinutes());
        assertEquals(SlaState.BREACHED, slaAfter.state());
        assertEquals(EmergencyLevel.NORMAL, service.getInitialTriageSeverity(reassessed));
        assertEquals(2, service.getTriageHistory(reassessed.getPatientId()).size());
    }

    @Test
    void dischargedPatientsExcludedFromWaitingStatsAndZeroEligibleHandledSafely() throws InterruptedException {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-17T08:00:00Z"));
        Clock clock = mutableClock(currentInstant);
        HospitalService service = new HospitalService(inMemoryConnectionManager(), clock);

        // Zero waiting patients -> no division by zero
        HospitalAnalytics.Overview emptyOverview = service.getAnalytics();
        assertEquals(0, emptyOverview.getWaitingPatients());
        assertEquals(0.0, emptyOverview.getAverageWaitingMinutes());
        assertEquals(0.0, emptyOverview.getMaxWaitingMinutes());
        assertEquals(0.0, emptyOverview.getSlaCompliancePercentage());

        Patient p1 = service.registerPatient("Admit Then Discharge", 40, Gender.MALE, "", "Chest pain", EmergencyLevel.CRITICAL);
        currentInstant.set(currentInstant.get().plus(Duration.ofMinutes(10)));
        service.admitPatient(p1.getPatientId(), "D-101", "B-201");
        service.dischargePatient(p1.getPatientId());

        // Discharged patient must NOT count as currently waiting
        assertTrue(service.getTriageQueue().isEmpty());
        assertEquals(0, service.getSlaSummary().waitingCount());
        assertEquals(0, service.getAnalytics().getWaitingPatients());
        assertEquals(1, service.getAnalytics().getHistoricalAdmittedCount());
    }

    @Test
    void analyticsSlaCountsComplianceAndPriorityQueueIntegrationWithSampleSandbox() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneId.systemDefault());
        HospitalService sandbox = SampleDataInitializer.createIsolatedSampleService(fixedClock);

        WaitTimeSlaMonitor.SlaSummary summary = sandbox.getSlaSummary();
        assertEquals(5, summary.waitingCount());
        assertEquals(1, summary.approachingCount()); // Priya (CRITICAL 4m/5m = 80%)
        assertEquals(2, summary.breachedCount());    // Marcus (CRITICAL 12m/5m) & Elena (URGENT 40m/30m)
        assertEquals(2, summary.criticalWaitingCount());
        assertNotNull(summary.mostOverdue());
        assertEquals("Marcus Holloway", summary.mostOverdue().patient().getName());

        HospitalAnalytics.Overview analytics = sandbox.getAnalytics();
        assertEquals(5, analytics.getWaitingPatients());
        assertEquals(1, analytics.getApproachingSlaCount());
        assertEquals(2, analytics.getBreachedSlaCount());
        assertEquals(40.0, analytics.getMaxWaitingMinutes(), 0.01);
        // 3 within threshold (Priya, David, Hannah) / 5 waiting * 100 = 60.0%
        assertEquals(60.0, analytics.getSlaCompliancePercentage(), 0.01);

        // Priority Queue preserves clinical triage order (CRITICAL before URGENT before NORMAL)
        List<WaitTimeSlaMonitor.PatientSlaStatus> queue = sandbox.getWaitingSlaStatuses();
        assertEquals(5, queue.size());
        assertEquals("Marcus Holloway", queue.get(0).patient().getName());
        assertEquals(SlaState.BREACHED, queue.get(0).state());
        assertEquals("Priya Nair", queue.get(1).patient().getName());
        assertEquals(SlaState.APPROACHING, queue.get(1).state());
        assertEquals("Elena Vance", queue.get(2).patient().getName());
        assertEquals(SlaState.BREACHED, queue.get(2).state());
        assertEquals("David Morales", queue.get(3).patient().getName());
        assertEquals(SlaState.NORMAL, queue.get(3).state());
        assertEquals("Hannah Brooks", queue.get(4).patient().getName());
        assertEquals(SlaState.NORMAL, queue.get(4).state());
    }

    @Test
    void consoleDashboardPriorityQueueAndAnalyticsRenderSlaStatusWithTestFixtures() {
        HospitalService fixtureService = SampleDataInitializer.createIsolatedSampleService();
        String input = String.join("\n",
                "2",
                "7",
                "0", "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(fixtureService, new Scanner(input)).start();
        } finally {
            System.setOut(previousOutput);
        }

        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("SLA MONITOR: Waiting: 5 | Approaching: 1 | Breached: 2"));
        assertTrue(console.contains("Most Overdue: P-2 Marcus Holloway"));
        assertTrue(console.contains("SLA BREACHED:"));
        assertTrue(console.contains("SLA APPROACHING:"));
        assertTrue(console.contains("BREACHED"));
        assertTrue(console.contains("APPROACHING"));
        assertTrue(console.contains("CURRENT WAIT-TIME & SLA COMPLIANCE"));
        assertTrue(console.contains("SLA compliance rate"));
        assertFalse(console.contains("[ERROR]"));
    }

    private Patient patientWithWait(String id, EmergencyLevel severity, Instant now, long minutesAgo) {
        Patient patient = new Patient(id, id, 30, Gender.OTHER, "", "Symptoms", severity);
        patient.setArrivalTimeMillis(now.minus(Duration.ofMinutes(minutesAgo)).toEpochMilli());
        return patient;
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
