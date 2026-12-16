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

    private DatabaseConnectionManager inMemoryConnectionManager() {
        return new DatabaseConnectionManager() {
            @Override
            public Connection getConnection() {
                return null;
            }
        };
    }
}
