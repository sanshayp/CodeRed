package com.codered;

import com.codered.enums.BedStatus;
import com.codered.service.HospitalService;
import com.codered.ui.ConsoleMenu;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleMenuTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void menuSupportsRegistrationSearchTriageAdmissionDischargeAnalyticsAuditAndCsvExport() throws Exception {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Path csvPath = temporaryDirectory.resolve("summary.csv");
        String input = String.join("\n",
                "1", "5", "Ava Patient", "32", "1", "555-0101", "Fever", "1", "0",
                "2",
                "5", "1", "1", "1", "y",
                "3", "2",
                "3", "3", "1", "D-101",
                "3", "1",
                "4", "2",
                "4", "4", "Emergency",
                "4", "5", "2", "Emergency",
                "4", "0",
                "7",
                "8",
                "6", "1", "y",
                "10", "1", "D-101", "Acute febrile illness", "Patient alert and hydrated", "Oral antipyretics", "Paracetamol 500mg", "Return if fever persists",
                "13", "1", "88", "122", "78", "38.2", "97", "18",
                "14", "1", "2", "Mild oxygen dip observed", "D-101", "y",
                "11", "1", "P-1", "0",
                "12",
                "find Ava",
                "9", csvPath.toString(),
                "1", "2", "2", "Ava", "0", "4", "P-1", "3", "1", "0", "0",
                "0", "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(service, new Scanner(input)).start();
        } finally {
            System.setOut(previousOutput);
        }

        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("LIVE OPERATIONS DASHBOARD"));
        assertTrue(console.contains("TRIAGE QUEUE"));
        assertTrue(console.contains("CRITICAL CASES IN QUEUE"));
        assertTrue(console.contains("ADMISSION CONFIRMATION"));
        assertTrue(console.contains("Patient admitted."));
        assertTrue(console.contains("Patient discharged."));
        assertTrue(console.contains("DOCTOR DIRECTORY"));
        assertTrue(console.contains("Active cases"));
        assertTrue(console.contains("BED INVENTORY"));
        assertTrue(console.contains("PREFERRED"));
        assertTrue(console.contains("HOSPITAL ANALYTICS"));
        assertTrue(console.contains("ADMISSION / DISCHARGE AUDIT"));
        assertTrue(console.contains("CSV exported"));
        assertTrue(console.contains("PATIENT DETAILS"));
        assertTrue(console.contains("PATIENT HISTORY REPORT"));
        assertTrue(console.contains("TRIAGE & REASSESSMENT HISTORY"));
        assertTrue(console.contains("VITALS HISTORY (CHRONOLOGICAL)"));
        assertTrue(console.contains("CLINICAL ENCOUNTER"));
        assertTrue(console.contains("Acute febrile illness"));
        assertTrue(console.contains("Paracetamol 500mg"));
        assertTrue(console.contains("Return if fever persists"));
        assertTrue(console.contains("Mild oxygen dip observed"));
        assertTrue(console.contains("CONSOLIDATED CLINICAL TIMELINE"));
        assertTrue(console.contains("ADMISSION & DISCHARGE HISTORY"));
        assertTrue(console.contains("EMERGENCY SUMMARY"));
        assertTrue(console.contains("OPERATIONAL OVERVIEW"));
        assertFalse(console.contains("[ERROR]"));
        assertTrue(Files.readString(csvPath).contains("total_patients,1"));
        assertFalse(service.getPatients().get(0).isAdmitted());
        assertTrue(service.getDoctors().get(0).isAvailable());
        assertTrue(service.getBeds().stream().allMatch(bed -> bed.getStatus() == BedStatus.AVAILABLE));
        assertEquals(2, service.getAuditLog().size());
    }

    @Test
    void invalidMainMenuInputIsRejectedWithoutTerminatingTheApplication() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        String input = String.join("\n", "not-a-number", "0", "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(service, new Scanner(input)).start();
        } finally {
            System.setOut(previousOutput);
        }
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("whole number from 0 to 9"));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("session closed"));
    }

    @Test
    void patientHistoryEmptyStateAndClinicalInputValidationBehaveCleanly() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        String input = String.join("\n",
                "1", "5", "Leo Vance", "44", "1", "555-0122", "Headache", "3", "0",
                "11", "1", "P-1", "0",
                "13", "1", "999", "80", "110", "120", "75", "55.0", "37.2", "150", "98", "0", "16",
                "14", "1", "3", "2", "Condition worsened", "D-101", "n",
                "0", "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(service, new Scanner(input)).start();
        } finally {
            System.setOut(previousOutput);
        }

        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("No triage reassessments recorded for P-1."));
        assertTrue(console.contains("No vitals measurements recorded for P-1."));
        assertTrue(console.contains("No clinical encounter records found for P-1."));
        assertTrue(console.contains("Diastolic BP must be lower than systolic BP"));
        assertTrue(console.contains("Patient is already at NORMAL severity."));
        assertTrue(console.contains("Triage reassessment cancelled; severity unchanged."));
        assertEquals(com.codered.enums.EmergencyLevel.NORMAL, service.getPatients().get(0).getEmergencyLevel());
        assertEquals(1, service.getVitalsHistory("P-1").size());
    }

    @Test
    void testFixtureServiceRunsIsolatedWithoutMixingWithProductionPatientsOrShowingSandboxMenu() {
        HospitalService primary = new HospitalService(inMemoryConnectionManager());
        primary.registerPatient("Real Live Patient", 50,
                com.codered.enums.Gender.MALE, "555-0001", "Chest pain", com.codered.enums.EmergencyLevel.URGENT);

        HospitalService fixture = SampleDataInitializer.createIsolatedSampleService();
        String fixtureInput = String.join("\n",
                "2",
                "11", "1", "P-1", "0",
                "0", "");
        ByteArrayOutputStream fixtureOutput = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(fixtureOutput, true, StandardCharsets.UTF_8));
            new ConsoleMenu(fixture, new Scanner(fixtureInput)).start();
        } finally {
            System.setOut(previousOutput);
        }

        String fixtureConsole = fixtureOutput.toString(StandardCharsets.UTF_8);
        assertTrue(fixtureConsole.contains("Marcus Holloway"));
        assertTrue(fixtureConsole.contains("Elena Vance"));
        assertTrue(fixtureConsole.contains("Acute bronchitis with transient hypoxia"));
        assertFalse(fixtureConsole.contains("Real Live Patient"));
        assertFalse(fixtureConsole.contains("Load Sample Data"));

        String primaryInput = String.join("\n", "15", "1", "4", "P-1", "0", "0", "");
        ByteArrayOutputStream primaryOutput = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(primaryOutput, true, StandardCharsets.UTF_8));
            new ConsoleMenu(primary, new Scanner(primaryInput)).start();
        } finally {
            System.setOut(previousOutput);
        }
        String primaryConsole = primaryOutput.toString(StandardCharsets.UTF_8);
        assertTrue(primaryConsole.contains("whole number from 0 to 9"));
        assertTrue(primaryConsole.contains("Real Live Patient"));
        assertFalse(primaryConsole.contains("Marcus Holloway"));
        assertFalse(primaryConsole.contains("Load Sample Data"));
        assertEquals(1, primary.getPatients().size());
    }

    @Test
    void doctorAllocationAndWorkloadConsoleFlowSupportsConfirmRejectReassignAndNoEligibleMessage() {
        HospitalService fixture = SampleDataInitializer.createIsolatedSampleService();
        String input = String.join("\n",
                // Reject recommendation for P-2 (Marcus Holloway -> Cardiology -> D-103)
                "3", "6", "P-2", "", "1", "n",
                // Confirm allocation for P-2 -> D-103
                "3", "6", "P-2", "", "1", "y",
                // View D-103 workload & assigned patients
                "3", "5", "D-103",
                // Reassign P-2 from D-103 to D-101 (Emergency Medicine)
                "3", "9", "1", "Emergency Medicine", "1", "y",
                // Set D-103 off-duty -> now no Cardiology doctor is eligible (D-105 is also off-duty)
                "3", "8", "D-103", "2",
                // Check off-duty list
                "3", "4",
                // Try allocating Cardiology for P-1 -> no eligible doctor message
                "3", "6", "P-1", "Cardiology",
                // Release P-2 allocation from D-101
                "3", "7", "1", "y",
                "0", "");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            new ConsoleMenu(fixture, new Scanner(input)).start();
        } finally {
            System.setOut(previousOutput);
        }

        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("RECOMMENDED DOCTOR"));
        assertTrue(console.contains("Doctor allocation cancelled; no assignment was made."));
        assertTrue(console.contains("Allocated D-103 (Dr. Nia Ahmed) to P-2."));
        assertTrue(console.contains("DOCTOR WORKLOAD SUMMARY"));
        assertTrue(console.contains("ASSIGNED PATIENTS"));
        assertTrue(console.contains("Marcus Holloway"));
        assertTrue(console.contains("Reassigned P-2 from D-103 to D-101"));
        assertTrue(console.contains("is now OFF-DUTY."));
        assertTrue(console.contains("No eligible on-duty doctor found for specialization 'Cardiology'"));
        assertTrue(console.contains("Released doctor allocation D-101 from P-2."));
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
