package com.codered.ui;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;

public class ConsoleUI {
    private static final String RESET = "\u001B[0m";
    private static final String WHITE_BOLD = "\u001B[1;97m";
    private static final String GRAY = "\u001B[90m";
    private static final String INVERSE = "\u001B[7;30;47m";
    private static final String UNDERLINE = "\u001B[4;97m";
    private static final int PANEL_WIDTH = 76;
    private static final int MAX_COLUMN_WIDTH = 30;

    private final Scanner scanner;
    private final boolean ansiEnabled;

    public ConsoleUI(Scanner scanner) {
        this.scanner = scanner;
        this.ansiEnabled = supportsAnsi();
    }

    public void header(String title, String subtitle) {
        System.out.println();
        border();
        System.out.println(color(WHITE_BOLD, center("CODERED | EMERGENCY MANAGEMENT", PANEL_WIDTH)));
        System.out.println(color(WHITE_BOLD, center(title, PANEL_WIDTH)));
        if (subtitle != null && !subtitle.isBlank()) {
            System.out.println(color(GRAY, center(subtitle, PANEL_WIDTH)));
        }
        border();
    }

    public void footer(String message) {
        separator();
        if (message != null && !message.isBlank()) {
            System.out.println(message);
        }
    }

    public void border() {
        System.out.println(color(WHITE_BOLD, "=".repeat(PANEL_WIDTH)));
    }

    public void separator() {
        System.out.println("-".repeat(PANEL_WIDTH));
    }

    public void menu(String heading, List<String> options) {
        System.out.println();
        System.out.println(color(WHITE_BOLD, heading));
        System.out.println(color(GRAY, "-".repeat(Math.min(PANEL_WIDTH, Math.max(24, heading.length())))));
        for (int index = 0; index < options.size(); index++) {
            String option = options.get(index);
            System.out.println(index == 0 ? color(INVERSE, " > " + option + " ") : "   " + option);
        }
        System.out.println(color(GRAY, "-".repeat(Math.min(PANEL_WIDTH, Math.max(24, heading.length())))));
    }

    public void table(String title, List<String> headers, List<List<String>> rows) {
        if (title != null && !title.isBlank()) {
            System.out.println();
            System.out.println(color(WHITE_BOLD, title));
        }
        List<Integer> widths = new ArrayList<>();
        for (int column = 0; column < headers.size(); column++) {
            int width = visibleLength(headers.get(column));
            for (List<String> row : rows) {
                if (column < row.size()) {
                    width = Math.max(width, visibleLength(row.get(column)));
                }
            }
            widths.add(Math.min(MAX_COLUMN_WIDTH, Math.max(4, width)));
        }

        printTableBorder(widths);
        printTableRow(headers, widths, true);
        printTableBorder(widths);
        for (List<String> row : rows) {
            printTableRow(row, widths, false);
        }
        printTableBorder(widths);
    }

    public String progressBar(double percentage, int width) {
        double clamped = Math.max(0, Math.min(100, percentage));
        int filled = (int) Math.round(clamped * width / 100.0);
        return "[" + "#".repeat(filled) + "-".repeat(Math.max(0, width - filled)) + "] "
                + String.format(Locale.ROOT, "%.1f%%", clamped);
    }

    public String severity(EmergencyLevel level) {
        if (level == null) {
            return "UNKNOWN";
        }
        String label = level.name();
        return switch (level) {
            case CRITICAL -> color(WHITE_BOLD, "!!! " + label + " !!!");
            case URGENT -> color(UNDERLINE, "! " + label + " !");
            case NORMAL -> color(GRAY, label);
        };
    }

    public String bedStatus(BedStatus status) {
        if (status == null) {
            return "UNKNOWN";
        }
        return switch (status) {
            case OCCUPIED -> color(WHITE_BOLD, "[OCCUPIED]");
            case CLEANING -> color(UNDERLINE, "[CLEANING]");
            case AVAILABLE -> color(GRAY, "[AVAILABLE]");
        };
    }

    public String availability(boolean available) {
        return available ? color(GRAY, "[AVAILABLE]") : color(WHITE_BOLD, "[BUSY]");
    }

    public void success(String message) {
        System.out.println(color(WHITE_BOLD, "[+] SUCCESS: " + message));
    }

    public void error(String message) {
        System.out.println(color(WHITE_BOLD, "[X] ERROR: " + message));
    }

    public void warning(String message) {
        System.out.println(color(UNDERLINE, "[!] WARNING: " + message));
    }

    public String prompt(String message) {
        System.out.print(message);
        System.out.flush();
        return scanner.hasNextLine() ? scanner.nextLine().trim() : null;
    }

    public String requiredText(String message) {
        while (true) {
            String value = prompt(message);
            if (value == null) {
                throw new InputClosedException();
            }
            if (!value.isBlank()) {
                return value;
            }
            warning("A value is required.");
        }
    }

    public int integer(String message, int minimum, int maximum) {
        while (true) {
            String input = prompt(message);
            if (input == null) {
                throw new InputClosedException();
            }
            try {
                int value = Integer.parseInt(input);
                if (value >= minimum && value <= maximum) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // Validation feedback is provided below.
            }
            warning("Enter a whole number from " + minimum + " to " + maximum + ".");
        }
    }

    public boolean confirm(String message) {
        while (true) {
            String input = prompt(message + " [y/n]: ");
            if (input == null) {
                throw new InputClosedException();
            }
            if (input.equalsIgnoreCase("y") || input.equalsIgnoreCase("yes")) {
                return true;
            }
            if (input.equalsIgnoreCase("n") || input.equalsIgnoreCase("no")) {
                return false;
            }
            warning("Enter y or n.");
        }
    }

    public String optionalText(String message) {
        String value = prompt(message);
        if (value == null) {
            throw new InputClosedException();
        }
        return value;
    }

    private void printTableBorder(List<Integer> widths) {
        StringBuilder border = new StringBuilder("+");
        for (int width : widths) {
            border.append("-".repeat(width + 2)).append("+");
        }
        System.out.println(color(WHITE_BOLD, border.toString()));
    }

    private void printTableRow(List<String> cells, List<Integer> widths, boolean heading) {
        StringBuilder row = new StringBuilder("|");
        for (int column = 0; column < widths.size(); column++) {
            String cell = column < cells.size() ? cells.get(column) : "";
            int width = widths.get(column);
            row.append(' ').append(pad(fit(cell, width), width)).append(" |");
        }
        System.out.println(color(heading ? WHITE_BOLD : GRAY, row.toString()));
    }

    private String fit(String value, int width) {
        String text = value == null ? "" : value;
        if (visibleLength(text) <= width) {
            return text;
        }
        if (width <= 3) {
            return text.substring(0, width);
        }
        return text.substring(0, width - 3) + "...";
    }

    private String pad(String value, int width) {
        return value + " ".repeat(Math.max(0, width - visibleLength(value)));
    }

    private int visibleLength(String value) {
        return value.replaceAll("\u001B\\[[;\\d]*m", "").length();
    }

    private String color(String code, String value) {
        return ansiEnabled ? code + value + RESET : value;
    }

    private String center(String value, int width) {
        if (value.length() >= width) {
            return value;
        }
        int left = (width - value.length()) / 2;
        return " ".repeat(left) + value;
    }

    private boolean supportsAnsi() {
        if (System.getenv("NO_COLOR") != null
                || System.getenv("CODERED_NO_COLOR") != null
                || "dumb".equalsIgnoreCase(System.getenv("TERM"))) {
            return false;
        }
        return System.console() != null
                || System.getenv("WT_SESSION") != null
                || System.getenv("ANSICON") != null
                || "ON".equalsIgnoreCase(System.getenv("ConEmuANSI"))
                || System.getenv("TERM") != null;
    }

    public static final class InputClosedException extends RuntimeException {
    }
}
