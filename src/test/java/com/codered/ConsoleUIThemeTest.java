package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.ui.ConsoleUI;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleUIThemeTest {
    private static final Set<String> ALLOWED_ANSI_CODES = Set.of(
            "0", "1", "4", "7",
            "38", "48", "2",
            "17", "24", "39",
            "34", "211", "238",
            "239", "68",
            "197", "94",
            "161", "170"
    );

    @Test
    void themeUsesConfiguredPaletteAndTextualSeverityMarkers() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            ConsoleUI ui = new ConsoleUI(new Scanner(""));
            ui.dashboardBanner("CODERED // EMERGENCY OPERATIONS", "DB: CONNECTED (MySQL)", true);
            ui.kpiCards(List.of(
                    new ConsoleUI.KpiCard("WAITING", "31", ConsoleUI.Tone.CYAN, "▲ +4 last hr", ConsoleUI.Tone.CYAN),
                    new ConsoleUI.KpiCard("CRITICAL", "[ 9 ]", ConsoleUI.Tone.RED, "!! IMMEDIATE", ConsoleUI.Tone.RED),
                    new ConsoleUI.KpiCard("BEDS FREE", "2 / 12", ConsoleUI.Tone.GREEN, ui.blockBar(83, 8), ConsoleUI.Tone.GREEN),
                    new ConsoleUI.KpiCard("DOCTORS FREE", "3 / 23", ConsoleUI.Tone.GREEN, ui.blockBar(13, 8), ConsoleUI.Tone.GREEN)
            ));
            ui.commandGrid("LIVE OPERATIONS DASHBOARD");
            ui.menu("MENU", List.of("1. Continue", "0. Exit"));
            ui.table("SEVERITY", List.of("Critical", "Urgent", "Normal"),
                    List.of(List.of(
                            ui.severity(EmergencyLevel.CRITICAL),
                            ui.severity(EmergencyLevel.URGENT),
                            ui.severity(EmergencyLevel.NORMAL)
                    )));
        } finally {
            System.setOut(previousOutput);
        }

        String rendered = output.toString(StandardCharsets.UTF_8);
        assertTrue(rendered.contains("CODERED // EMERGENCY OPERATIONS"));
        assertTrue(rendered.contains("DB: CONNECTED (MySQL)"));
        assertTrue(rendered.contains("WAITING"));
        assertTrue(rendered.contains("CRITICAL"));
        assertTrue(rendered.contains("BEDS FREE"));
        assertTrue(rendered.contains("DOCTORS FREE"));
        assertTrue(rendered.contains("!!! CRITICAL !!!"));
        assertTrue(rendered.contains("! URGENT !"));
        assertTrue(rendered.contains("NORMAL"));
        assertTrue(rendered.contains("   1. Continue"));
        assertFalse(rendered.contains(" > 1. Continue"));

        Matcher ansiSequences = Pattern.compile("\\u001B\\[([0-9;]*)m").matcher(rendered);
        while (ansiSequences.find()) {
            for (String code : ansiSequences.group(1).split(";")) {
                assertTrue(ALLOWED_ANSI_CODES.contains(code),
                        "Unexpected ANSI code outside configured palette: " + code);
            }
        }
    }

    @Test
    void wideTablesAndDashboardStayWithinTheConsolePanel() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            ConsoleUI ui = new ConsoleUI(new Scanner(""));
            ui.dashboardBanner("CODERED // EMERGENCY OPERATIONS", "DB: CONNECTED (MySQL)", true);
            ui.kpiCards(List.of(
                    new ConsoleUI.KpiCard("WAITING", "31", ConsoleUI.Tone.CYAN, "▲ +4 last hr", ConsoleUI.Tone.CYAN),
                    new ConsoleUI.KpiCard("CRITICAL", "[ 9 ]", ConsoleUI.Tone.RED, "!! IMMEDIATE", ConsoleUI.Tone.RED),
                    new ConsoleUI.KpiCard("BEDS FREE", "0 / 12", ConsoleUI.Tone.RED, ui.blockBar(100, 8), ConsoleUI.Tone.RED),
                    new ConsoleUI.KpiCard("DOCTORS FREE", "3 / 23", ConsoleUI.Tone.GREEN, ui.blockBar(13, 8), ConsoleUI.Tone.GREEN)
            ));
            ui.table("PATIENT RECORDS",
                    List.of("Patient ID", "Name", "Age", "Gender", "Severity", "Status", "Doctor", "Wait"),
                    List.of(List.of("P-12345", "A patient with a very long name that needs truncation",
                            "42", "FEMALE", ui.severity(EmergencyLevel.CRITICAL), "WAITING",
                            "D-101", "12h 34m")));
        } finally {
            System.setOut(previousOutput);
        }

        String rendered = output.toString(StandardCharsets.UTF_8)
                .replaceAll("\u001B\\[[;\\d]*m", "");
        assertTrue(rendered.contains("..."));
        assertTrue(rendered.lines()
                .filter(line -> line.startsWith("+") || line.startsWith("|")
                        || line.startsWith("╔") || line.startsWith("║")
                        || line.startsWith("┌") || line.startsWith("│"))
                .allMatch(line -> line.length() <= 76));
    }
}
