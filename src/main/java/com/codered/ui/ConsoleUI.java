package com.codered.ui;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.SlaState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ConsoleUI {
    private static final String RESET = "\u001B[0m";
    private static final Pattern ANSI_PATTERN = Pattern.compile("\u001B\\[[0-9;]*m");
    private static final String BG_CHARCOAL = "\u001B[48;2;17;24;39m";
    private static final String CYAN = "\u001B[38;2;34;211;238m";
    private static final String CYAN_BOLD = "\u001B[1;38;2;34;211;238m";
    private static final String RED_BOLD = "\u001B[1;38;2;239;68;68m";
    private static final String GREEN = "\u001B[38;2;34;197;94m";
    private static final String GREEN_BOLD = "\u001B[1;38;2;34;197;94m";
    private static final String GRAY = "\u001B[38;2;161;161;170m";
    private static final String UNDERLINE = "\u001B[4m";
    private static final int PANEL_WIDTH = 76;
    private static final int MAX_COLUMN_WIDTH = 30;
    private static final int CARD_INNER_WIDTH = 15;

    private final Scanner scanner;
    private final boolean ansiEnabled;

    public ConsoleUI(Scanner scanner) {
        this.scanner = scanner;
        this.ansiEnabled = supportsAnsi();
    }

    public void dashboardBanner(String leftTitle, String rightStatus, boolean dbConnected) {
        System.out.println();
        int innerWidth = PANEL_WIDTH - 2;
        String top = "╔" + "═".repeat(innerWidth) + "╗";
        String bottom = "╚" + "═".repeat(innerWidth) + "╝";

        String leftPart = "  " + leftTitle;
        String rightPart = rightStatus + "  ";
        int gap = Math.max(1, innerWidth - leftPart.length() - rightPart.length());
        String statusCode = dbConnected ? GREEN_BOLD : RED_BOLD;

        System.out.println(panelLine(CYAN_BOLD, top));
        if (ansiEnabled) {
            System.out.println(BG_CHARCOAL + CYAN_BOLD + "║" + leftPart + " ".repeat(gap)
                    + statusCode + rightPart + CYAN_BOLD + "║" + RESET);
        } else {
            System.out.println("║" + leftPart + " ".repeat(gap) + rightPart + "║");
        }
        System.out.println(panelLine(CYAN_BOLD, bottom));
    }

    public void kpiCards(List<KpiCard> cards) {
        if (cards.isEmpty()) {
            return;
        }
        StringBuilder top = new StringBuilder();
        StringBuilder titles = new StringBuilder();
        StringBuilder values = new StringBuilder();
        StringBuilder footers = new StringBuilder();
        StringBuilder bottom = new StringBuilder();

        for (int index = 0; index < cards.size(); index++) {
            KpiCard card = cards.get(index);
            String spacer = index == 0 ? "" : "  ";
            top.append(spacer).append(panel(GRAY, "┌" + "─".repeat(CARD_INNER_WIDTH) + "┐"));
            bottom.append(spacer).append(panel(GRAY, "└" + "─".repeat(CARD_INNER_WIDTH) + "┘"));

            String titleText = " " + fit(card.title(), CARD_INNER_WIDTH - 1);
            titles.append(spacer).append(cardRow(pad(titleText, CARD_INNER_WIDTH), GRAY));
            values.append(spacer).append(cardRow(centerExact(fit(card.value(), CARD_INNER_WIDTH), CARD_INNER_WIDTH),
                    toneCode(card.valueTone())));
            String footerText = " " + fit(card.footer(), CARD_INNER_WIDTH - 2);
            footers.append(spacer).append(cardRow(pad(footerText, CARD_INNER_WIDTH), toneCode(card.footerTone())));
        }

        System.out.println();
        System.out.println(top);
        System.out.println(titles);
        System.out.println(values);
        System.out.println(footers);
        System.out.println(bottom);
    }

    public void commandGrid(String subtitle) {
        System.out.println();
        if (subtitle != null && !subtitle.isBlank()) {
            System.out.println(color(GRAY, "  " + subtitle));
        }
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
        System.out.println(formatColumns(
                color(CYAN_BOLD, "VIEW & SEARCH"),
                color(CYAN_BOLD, "CLINICAL WORKFLOW"),
                color(CYAN_BOLD, "REPORTS & EXIT")
        ));
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
        System.out.println(formatColumns(
                navItem("[1]", "Patient Registry"),
                navItem("[5]", "Admit Patient"),
                navItem("[7]", "Analytics")
        ));
        System.out.println(formatColumns(
                navItem("[2]", "Priority Queue"),
                navItem("[6]", "Discharge Patient"),
                navItem("[8]", "Audit Log")
        ));
        System.out.println(formatColumns(
                navItem("[3]", "Doctors & Workload"),
                navItem("[10]", "Clinical Encounter"),
                navItem("[9]", "Export CSV")
        ));
        System.out.println(formatColumns(
                navItem("[4]", "Beds & Occupancy"),
                navItem("[13]", "Record Vitals"),
                ""
        ));
        System.out.println(formatColumns(
                navItem("[11]", "Patient History"),
                navItem("[14]", "Triage Reassess"),
                ""
        ));
        System.out.println(formatColumns(
                navItem("[12]", "Emergency Summary"),
                "",
                navItem("[0]", "Exit")
        ));
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
    }

    public String blockBar(double percentage, int width) {
        double clamped = Math.max(0, Math.min(100, percentage));
        int filled = (int) Math.round(clamped * width / 100.0);
        int empty = Math.max(0, width - filled);
        return "█".repeat(filled) + "░".repeat(empty)
                + String.format(Locale.ROOT, "%4.0f%%", clamped);
    }

    public void header(String title, String subtitle) {
        System.out.println();
        border();
        System.out.println(panelLine(CYAN_BOLD, center("CODERED | EMERGENCY MANAGEMENT", PANEL_WIDTH)));
        System.out.println(panelLine(CYAN_BOLD, center(title, PANEL_WIDTH)));
        if (subtitle != null && !subtitle.isBlank()) {
            System.out.println(panelLine(GRAY, center(subtitle, PANEL_WIDTH)));
        }
        border();
    }

    public void footer(String message) {
        separator();
        if (message != null && !message.isBlank()) {
            System.out.println(color(GRAY, message));
        }
    }

    public void border() {
        System.out.println(panelLine(CYAN_BOLD, "=".repeat(PANEL_WIDTH)));
    }

    public void separator() {
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
    }

    public void menu(String heading, List<String> options) {
        System.out.println();
        System.out.println(color(CYAN_BOLD, heading));
        System.out.println(color(GRAY, "─".repeat(Math.min(PANEL_WIDTH, Math.max(24, heading.length())))));
        for (String option : options) {
            System.out.println(color(CYAN, "   " + option));
        }
        System.out.println(color(GRAY, "─".repeat(Math.min(PANEL_WIDTH, Math.max(24, heading.length())))));
    }

    public void table(String title, List<String> headers, List<List<String>> rows) {
        if (title != null && !title.isBlank()) {
            System.out.println();
            System.out.println(color(CYAN_BOLD, title));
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
        fitTableToPanel(widths);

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
            return color(GRAY, "UNKNOWN");
        }
        String label = level.name();
        return switch (level) {
            case CRITICAL -> color(RED_BOLD, "!!! " + label + " !!!");
            case URGENT -> color(CYAN_BOLD + UNDERLINE, "! " + label + " !");
            case NORMAL -> color(GRAY, label);
        };
    }

    public String bedStatus(BedStatus status) {
        if (status == null) {
            return color(GRAY, "UNKNOWN");
        }
        return switch (status) {
            case OCCUPIED -> color(RED_BOLD, "[OCCUPIED]");
            case CLEANING -> color(CYAN + UNDERLINE, "[CLEANING]");
            case AVAILABLE -> color(GREEN_BOLD, "[AVAILABLE]");
        };
    }

    public String availability(boolean available) {
        return available ? color(GREEN_BOLD, "[AVAILABLE]") : color(RED_BOLD, "[BUSY]");
    }

    public String slaState(SlaState state) {
        if (state == null) {
            return color(GRAY, "UNKNOWN");
        }
        return switch (state) {
            case BREACHED -> color(RED_BOLD, "BREACHED");
            case APPROACHING -> color(CYAN_BOLD, "APPROACHING");
            case NORMAL -> color(GREEN_BOLD, "NORMAL");
        };
    }

    public void info(String message) {
        System.out.println(color(CYAN, message));
    }

    public void success(String message) {
        System.out.println(color(GREEN_BOLD, "[+] SUCCESS: " + message));
    }

    public void error(String message) {
        System.out.println(color(RED_BOLD, "[X] ERROR: " + message));
    }

    public void warning(String message) {
        System.out.println(color(RED_BOLD, "[!] WARNING: " + message));
    }

    public void alert(String message) {
        System.out.println(color(RED_BOLD, "[!] " + message));
    }

    public String prompt(String message) {
        System.out.print(color(CYAN, message));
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

    private void fitTableToPanel(List<Integer> widths) {
        int contentWidth = PANEL_WIDTH - (3 * widths.size()) - 1;
        int totalWidth = widths.stream().mapToInt(Integer::intValue).sum();
        while (totalWidth > contentWidth) {
            int widestColumn = -1;
            for (int column = 0; column < widths.size(); column++) {
                if (widths.get(column) > 4
                        && (widestColumn < 0 || widths.get(column) > widths.get(widestColumn))) {
                    widestColumn = column;
                }
            }
            if (widestColumn < 0) {
                return;
            }
            widths.set(widestColumn, widths.get(widestColumn) - 1);
            totalWidth--;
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

    public double doubleValue(String message, double minimum, double maximum) {
        while (true) {
            String input = prompt(message);
            if (input == null) {
                throw new InputClosedException();
            }
            try {
                double value = Double.parseDouble(input);
                if (!Double.isNaN(value) && !Double.isInfinite(value) && value >= minimum && value <= maximum) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // Validation feedback is provided below.
            }
            warning(String.format(Locale.ROOT, "Enter a number from %.1f to %.1f.", minimum, maximum));
        }
    }

    public void detailBlock(String title, List<String[]> fields) {
        if (title != null && !title.isBlank()) {
            System.out.println();
            System.out.println(color(CYAN_BOLD, title));
        }
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
        for (String[] field : fields) {
            String label = field.length > 0 && field[0] != null ? field[0] : "";
            String value = field.length > 1 && field[1] != null && !field[1].isBlank() ? field[1] : "-";
            String prefix = "  " + label + ": ";
            int firstWidth = Math.max(20, PANEL_WIDTH - visibleLength(prefix));
            List<String> lines = wrapPlainText(value, firstWidth, PANEL_WIDTH - 4);
            System.out.println(color(CYAN_BOLD, "  " + label + ": ") + color(GRAY, lines.get(0)));
            for (int i = 1; i < lines.size(); i++) {
                System.out.println(color(GRAY, "    " + lines.get(i)));
            }
        }
        System.out.println(color(GRAY, "─".repeat(PANEL_WIDTH)));
    }

    private List<String> wrapPlainText(String text, int firstLineWidth, int continuationWidth) {
        List<String> lines = new ArrayList<>();
        String remaining = text.trim();
        int maxWidth = firstLineWidth;
        while (remaining.length() > maxWidth) {
            int split = remaining.lastIndexOf(' ', maxWidth);
            if (split <= 0) {
                split = maxWidth;
            }
            lines.add(remaining.substring(0, split).trim());
            remaining = remaining.substring(split).trim();
            maxWidth = continuationWidth;
        }
        lines.add(remaining);
        return lines;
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
        System.out.println(color(CYAN, border.toString()));
    }

    private void printTableRow(List<String> cells, List<Integer> widths, boolean heading) {
        StringBuilder row = new StringBuilder("|");
        for (int column = 0; column < widths.size(); column++) {
            String cell = column < cells.size() ? cells.get(column) : "";
            int width = widths.get(column);
            row.append(' ').append(pad(fit(cell, width), width)).append(" |");
        }
        System.out.println(color(heading ? CYAN_BOLD : GRAY, row.toString()));
    }

    private String formatColumns(String col1, String col2, String col3) {
        return "  " + pad(col1, 28) + pad(col2, 28) + col3;
    }

    private String navItem(String key, String label) {
        return color(CYAN_BOLD, key) + " " + color(GRAY, label);
    }

    private String cardRow(String inner, String contentTone) {
        if (!ansiEnabled) {
            return "│" + inner + "│";
        }
        return BG_CHARCOAL + GRAY + "│" + contentTone + inner + GRAY + "│" + RESET;
    }

    private String panel(String tone, String text) {
        return ansiEnabled ? BG_CHARCOAL + tone + text + RESET : text;
    }

    private String panelLine(String tone, String text) {
        if (!ansiEnabled) {
            return text;
        }
        String padded = pad(text, PANEL_WIDTH);
        return BG_CHARCOAL + tone + padded + RESET;
    }

    private String toneCode(Tone tone) {
        return switch (tone) {
            case CYAN -> CYAN_BOLD;
            case RED -> RED_BOLD;
            case GREEN -> GREEN_BOLD;
            case GRAY -> GRAY;
        };
    }

    private String centerExact(String value, int width) {
        int len = visibleLength(value);
        if (len >= width) {
            return value;
        }
        int left = (width - len) / 2;
        int right = width - len - left;
        return " ".repeat(left) + value + " ".repeat(right);
    }

    private String fit(String value, int width) {
        String text = value == null ? "" : value;
        if (visibleLength(text) <= width) {
            return text;
        }
        String plain = stripAnsi(text);
        String clipped = width <= 3
                ? plain.substring(0, Math.min(width, plain.length()))
                : plain.substring(0, Math.min(width - 3, plain.length())) + "...";
        String styles = leadingAnsiCodes(text);
        return styles.isEmpty() ? clipped : styles + clipped + RESET;
    }

    private String stripAnsi(String value) {
        return ANSI_PATTERN.matcher(value).replaceAll("");
    }

    private String leadingAnsiCodes(String value) {
        if (!ansiEnabled) {
            return "";
        }
        StringBuilder codes = new StringBuilder();
        int index = 0;
        while (index < value.length() && value.charAt(index) == '\u001B') {
            Matcher matcher = ANSI_PATTERN.matcher(value);
            matcher.region(index, value.length());
            if (!matcher.lookingAt()) {
                break;
            }
            codes.append(matcher.group());
            index = matcher.end();
        }
        return codes.toString();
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

    public enum Tone {
        CYAN, RED, GREEN, GRAY
    }

    public record KpiCard(String title, String value, Tone valueTone, String footer, Tone footerTone) {
    }

    public static final class InputClosedException extends RuntimeException {
    }
}
