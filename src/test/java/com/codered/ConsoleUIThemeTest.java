package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.ui.ConsoleUI;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleUIThemeTest {
    @Test
    void themeUsesOnlyGrayscaleAnsiAndTextualSeverityMarkers() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previousOutput = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            ConsoleUI ui = new ConsoleUI(new Scanner(""));
            ui.header("THEME TEST", "Plain and readable");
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
        assertTrue(rendered.contains("!!! CRITICAL !!!"));
        assertTrue(rendered.contains("! URGENT !"));
        assertTrue(rendered.contains("NORMAL"));
        assertTrue(rendered.contains(" > 1. Continue"));
        assertFalse(rendered.matches("(?s).*\\u001B\\[(3[1-6]|9[1-6])(?:;\\d+)*m.*"));

        Matcher ansiSequences = Pattern.compile("\\u001B\\[([0-9;]*)m").matcher(rendered);
        while (ansiSequences.find()) {
            for (String code : ansiSequences.group(1).split(";")) {
                assertTrue(List.of("0", "1", "4", "7", "30", "47", "90", "97").contains(code),
                        "Unexpected non-grayscale ANSI code: " + code);
            }
        }
    }
}
