package com.codered.ui;

import com.codered.analytics.HospitalAnalytics;
import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Admission;
import com.codered.model.AuditLogEntry;
import com.codered.model.Bed;
import com.codered.model.Doctor;
import com.codered.model.Patient;
import com.codered.service.HospitalService;
import com.codered.service.TriageManager;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class ConsoleMenu {
    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final HospitalService hospitalService;
    private final ConsoleUI ui;

    public ConsoleMenu() {
        this(new HospitalService(), new Scanner(System.in));
    }

    public ConsoleMenu(HospitalService hospitalService, Scanner scanner) {
        this.hospitalService = hospitalService;
        this.ui = new ConsoleUI(scanner);
    }

    public void start() {
        try {
            while (true) {
                try {
                    showDashboard();
                    ui.menu("MAIN MENU", List.of(
                            "PATIENTS   1. Patient registry / search",
                            "TRIAGE     2. Priority queue",
                            "RESOURCES  3. Doctors and workload",
                            "           4. Beds and occupancy",
                            "CARE       5. Admit patient",
                            "           6. Discharge patient",
                            "INSIGHTS   7. Analytics",
                            "           8. Admission / discharge audit log",
                            "           9. Export CSV report",
                            "SYSTEM     0. Exit"
                    ));
                    int choice = ui.integer("Select an option: ", 0, 9);
                    switch (choice) {
                        case 1 -> patientRegistry();
                        case 2 -> showTriageQueue();
                        case 3 -> doctorDirectory();
                        case 4 -> bedDirectory();
                        case 5 -> admitPatientFlow();
                        case 6 -> dischargePatientFlow();
                        case 7 -> showAnalytics();
                        case 8 -> showAuditLog();
                        case 9 -> exportReport();
                        case 0 -> {
                            ui.footer("CodeRed session closed.");
                            return;
                        }
                        default -> throw new IllegalStateException("Unexpected menu choice: " + choice);
                    }
                } catch (ConsoleUI.InputClosedException e) {
                    ui.footer("Input closed. CodeRed session ended.");
                    return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    ui.error("The operation was interrupted. No further work will be started.");
                } catch (Exception e) {
                    ui.error(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
            }
        } finally {
            hospitalService.close();
        }
    }

    private void showDashboard() {
        List<Doctor> doctors = hospitalService.getDoctors();
        List<Bed> beds = hospitalService.getBeds();
        List<Admission> activeAdmissions = hospitalService.getActiveAdmissions();
        List<Patient> waitingQueue = hospitalService.getTriageQueue();
        long waiting = waitingQueue.size();
        long critical = waitingQueue.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.CRITICAL)
                .count();
        long availableBeds = beds.stream().filter(Bed::isAvailable).count();
        long availableDoctors = doctors.stream().filter(Doctor::isAvailable).count();

        ui.header("LIVE OPERATIONS DASHBOARD", "Emergency care | Triage | Resources");
        ui.table("CURRENT STATUS", List.of("Metric", "Value", "Metric", "Value"), List.of(
                List.of("Patients waiting", Long.toString(waiting), "Active admissions", Integer.toString(activeAdmissions.size())),
                List.of("Critical alerts", Long.toString(critical), "Available doctors", Long.toString(availableDoctors)),
                List.of("Available beds", Long.toString(availableBeds), "Total beds", Integer.toString(beds.size()))
        ));
        if (critical > 0) {
            ui.warning(critical + " critical patient(s) require immediate attention.");
        }
    }

    private void patientRegistry() {
        boolean keepBrowsing = true;
        while (keepBrowsing) {
            ui.header("PATIENT REGISTRY", "Search records, apply filters, or inspect a patient");
            ui.menu("REGISTRY ACTION", List.of(
                    "1. View all patients",
                    "2. Search by patient ID, name, contact, or symptoms",
                    "3. Filter by severity and care status",
                    "4. Patient details",
                    "5. Register a patient",
                    "0. Back to dashboard"
            ));
            int choice = ui.integer("Select an option: ", 0, 5);
            switch (choice) {
                case 0 -> keepBrowsing = false;
                case 1 -> showPatients(hospitalService.getPatients());
                case 2 -> {
                    String query = ui.requiredText("Search term: ").toLowerCase(Locale.ROOT);
                    showPatients(hospitalService.getPatients().stream()
                            .filter(patient -> patientSearchMatches(patient, query))
                            .toList());
                }
                case 3 -> filterPatients();
                case 4 -> showPatientDetails(ui.requiredText("Patient ID: "));
                case 5 -> registerPatientFlow();
                default -> throw new IllegalStateException("Unexpected registry choice: " + choice);
            }
        }
    }

    private void registerPatientFlow() {
        ui.header("PATIENT REGISTRATION", "Enter the patient's arrival details");
        String name = ui.requiredText("Patient name: ");
        int age = ui.integer("Age (0-130): ", 0, 130);
        Gender gender = chooseEnum("Gender", Gender.values());
        String contact = ui.optionalText("Contact (optional): ");
        String symptoms = ui.requiredText("Symptoms: ");
        EmergencyLevel emergencyLevel = chooseEnum("Emergency severity", EmergencyLevel.values());
        Patient patient = hospitalService.registerPatient(
                name, age, gender, contact, symptoms, emergencyLevel);
        ui.success("Patient registered: " + patient.getPatientId()
                + " | triage priority " + emergencyLevel.getPriorityRank());
    }

    private <T extends Enum<T>> T chooseEnum(String title, T[] values) {
        List<String> options = new ArrayList<>();
        for (int index = 0; index < values.length; index++) {
            options.add((index + 1) + ". " + values[index].name());
        }
        ui.menu(title, options);
        return values[ui.integer("Select a value: ", 1, values.length) - 1];
    }

    private void filterPatients() {
        List<Patient> patients = hospitalService.getPatients();
        ui.menu("SEVERITY FILTER", List.of("0. All severities", "1. Critical", "2. Urgent", "3. Normal"));
        int severityChoice = ui.integer("Severity: ", 0, 3);
        ui.menu("CARE STATUS FILTER", List.of("0. All patients", "1. Waiting", "2. Admitted", "3. Discharged"));
        int statusChoice = ui.integer("Care status: ", 0, 3);

        EmergencyLevel severity = switch (severityChoice) {
            case 1 -> EmergencyLevel.CRITICAL;
            case 2 -> EmergencyLevel.URGENT;
            case 3 -> EmergencyLevel.NORMAL;
            default -> null;
        };
        Predicate<Patient> filter = patient -> severity == null || patient.getEmergencyLevel() == severity;
        if (statusChoice == 1) {
            filter = filter.and(patient -> patientStatus(patient).equals("WAITING"));
        } else if (statusChoice == 2) {
            filter = filter.and(Patient::isAdmitted);
        } else if (statusChoice == 3) {
            filter = filter.and(patient -> patientStatus(patient).equals("DISCHARGED"));
        }
        showPatients(patients.stream().filter(filter).toList());
    }

    private String patientStatus(Patient patient) {
        if (patient.isAdmitted()) {
            return "ADMITTED";
        }
        if (hospitalService.hasAdmissionHistory(patient.getPatientId())) {
            return "DISCHARGED";
        }
        return "WAITING";
    }

    private void showPatients(List<Patient> patients) {
        if (patients.isEmpty()) {
            showEmpty("No matching patient records.");
            return;
        }
        List<List<String>> rows = patients.stream()
                .sorted(Comparator.comparingLong(Patient::getArrivalTimeMillis).reversed())
                .map(patient -> List.of(
                        patient.getPatientId(),
                        patient.getName(),
                        Integer.toString(patient.getAge()),
                        patient.getGender().name(),
                        ui.severity(patient.getEmergencyLevel()),
                        patientStatus(patient),
                        safe(patient.getDoctorId()),
                        patientStatus(patient).equals("WAITING") ? waitingTime(patient) : "-"
                ))
                .toList();
        ui.table("PATIENT RECORDS", List.of(
                "Patient ID", "Name", "Age", "Gender", "Severity", "Status", "Doctor", "Wait"
        ), rows);
    }

    private void showPatientDetails(String patientId) {
        Patient patient = hospitalService.getPatients().stream()
                .filter(record -> record.getPatientId().equalsIgnoreCase(patientId))
                .findFirst()
                .orElse(null);
        if (patient == null) {
            ui.error("No patient found with ID " + patientId + ".");
            return;
        }
        ui.header("PATIENT DETAILS", patient.getPatientId());
        ui.table("CLINICAL / REGISTRATION SUMMARY", List.of("Field", "Value"), List.of(
                List.of("Name", patient.getName()),
                List.of("Age / gender", patient.getAge() + " / " + patient.getGender()),
                List.of("Contact", safe(patient.getContact())),
                List.of("Symptoms", safe(patient.getSymptoms())),
                List.of("Severity", ui.severity(patient.getEmergencyLevel())),
                List.of("Status", patientStatus(patient)),
                List.of("Assigned doctor", safe(patient.getDoctorId())),
                List.of("Arrival", Instant.ofEpochMilli(patient.getArrivalTimeMillis()).toString()),
                List.of("Waiting time", patientStatus(patient).equals("WAITING") ? waitingTime(patient) : "-")
        ));
        List<Admission> history = hospitalService.getAdmissionsFor(patient.getPatientId());
        if (!history.isEmpty()) {
            List<List<String>> rows = new ArrayList<>();
            for (Admission admission : history) {
                String dischargedAt;
                if (admission.getDischargedAt() != null) {
                    dischargedAt = admission.getDischargedAt().format(TIMESTAMP_FORMAT);
                } else {
                    dischargedAt = admission.isActive() ? "still admitted" : "-";
                }
                rows.add(List.of(
                        admission.getAdmissionId(),
                        admission.getDoctorId(),
                        admission.getBedId(),
                        admission.getAdmittedAt().format(TIMESTAMP_FORMAT),
                        dischargedAt));
            }
            ui.table("ADMISSION HISTORY", List.of("Admission", "Doctor", "Bed", "Admitted", "Discharged"), rows);
        }
    }

    private void showTriageQueue() {
        ui.header("TRIAGE QUEUE", "Highest acuity first; equal severity ordered by arrival");
        List<Patient> waiting = hospitalService.getTriageQueue();
        if (waiting.isEmpty()) {
            showEmpty("The triage queue is clear. No patients are waiting.");
            return;
        }
        if (waiting.stream().anyMatch(patient -> patient.getEmergencyLevel() == EmergencyLevel.CRITICAL)) {
            ui.warning("CRITICAL CASES IN QUEUE - prioritize immediate assessment.");
        }
        ui.table("WAITING PATIENTS", List.of("Priority", "Patient ID", "Name", "Severity", "Waiting"), waiting.stream()
                .map(patient -> List.of(
                        Integer.toString(patient.getEmergencyLevel().getPriorityRank()),
                        patient.getPatientId(),
                        patient.getName(),
                        ui.severity(patient.getEmergencyLevel()),
                        waitingTime(patient)
                ))
                .toList());
    }

    private void doctorDirectory() {
        List<Doctor> doctors = hospitalService.getDoctors();
        ui.header("DOCTOR DIRECTORY", "Availability and active patient workload");
        if (doctors.isEmpty()) {
            showEmpty("No doctor records are available.");
            return;
        }
        ui.menu("VIEW / FILTER", List.of(
                "0. All doctors",
                "1. Available doctors",
                "2. Busy doctors",
                "3. Search doctors"
        ));
        int choice = ui.integer("Select an option: ", 0, 3);
        if (choice == 3) {
            String query = ui.requiredText("Search ID, name, or specialization: ").toLowerCase(Locale.ROOT);
            doctors = doctors.stream().filter(doctor ->
                    contains(doctor.getDoctorId(), query)
                            || contains(doctor.getName(), query)
                            || contains(doctor.getSpecialization(), query)).toList();
        } else if (choice == 1) {
            doctors = doctors.stream().filter(Doctor::isAvailable).toList();
        } else if (choice == 2) {
            doctors = doctors.stream().filter(doctor -> !doctor.isAvailable()).toList();
        }
        if (doctors.isEmpty()) {
            showEmpty("No doctors match that view.");
            return;
        }
        Map<String, Long> workload = hospitalService.getActiveAdmissions().stream()
                .collect(Collectors.groupingBy(Admission::getDoctorId, Collectors.counting()));
        ui.table("DOCTORS", List.of("Doctor ID", "Name", "Specialization", "Availability", "Active cases"), doctors.stream()
                .map(doctor -> List.of(
                        doctor.getDoctorId(),
                        doctor.getName(),
                        doctor.getSpecialization(),
                        ui.availability(doctor.isAvailable()),
                        Long.toString(workload.getOrDefault(doctor.getDoctorId(), 0L))
                ))
                .toList());
    }

    private void bedDirectory() {
        List<Bed> beds = hospitalService.getBeds();
        ui.header("BED MANAGEMENT", "Current assignments and capacity");
        if (beds.isEmpty()) {
            showEmpty("No bed records are available.");
            return;
        }
        long occupied = beds.stream().filter(bed -> bed.getStatus() == BedStatus.OCCUPIED).count();
        long available = beds.stream().filter(bed -> bed.getStatus() == BedStatus.AVAILABLE).count();
        long cleaning = beds.stream().filter(bed -> bed.getStatus() == BedStatus.CLEANING).count();
        ui.table("OCCUPANCY SUMMARY", List.of("Total", "Available", "Occupied", "Cleaning", "Occupancy"), List.of(
                List.of(Integer.toString(beds.size()), Long.toString(available), Long.toString(occupied),
                Long.toString(cleaning), ui.progressBar(occupied * 100.0 / beds.size(), 14))
        ));
        ui.menu("BED VIEW", List.of(
                "0. All beds",
                "1. Available",
                "2. Occupied",
                "3. Cleaning",
                "4. Filter by department"
        ));
        int choice = ui.integer("Select an option: ", 0, 4);
        if (choice >= 1 && choice <= 3) {
            BedStatus selected = switch (choice) {
                case 1 -> BedStatus.AVAILABLE;
                case 2 -> BedStatus.OCCUPIED;
                default -> BedStatus.CLEANING;
            };
            beds = beds.stream().filter(bed -> bed.getStatus() == selected).toList();
        } else if (choice == 4) {
            String department = ui.requiredText("Department contains: ").toLowerCase(Locale.ROOT);
            beds = beds.stream().filter(bed -> contains(bed.getDepartmentName(), department)).toList();
        }
        if (beds.isEmpty()) {
            showEmpty("No beds match that view.");
            return;
        }
        ui.table("BED INVENTORY", List.of("Bed ID", "Department", "Status", "Assigned patient"), beds.stream()
                .map(bed -> List.of(
                        bed.getBedId(),
                        bed.getDepartmentName(),
                        ui.bedStatus(bed.getStatus()),
                        safe(bed.getPatientId())
                ))
                .toList());
    }

    private void admitPatientFlow() throws InterruptedException {
        ui.header("PATIENT ADMISSION", "Select and confirm each resource assignment");
        List<String> activePatientIds = hospitalService.getActiveAdmissions().stream()
                .map(Admission::getPatientId)
                .toList();
        List<Patient> candidates = hospitalService.getTriageQueue().stream()
                .filter(patient -> !patient.isAdmitted() && !activePatientIds.contains(patient.getPatientId()))
                .sorted(TriageManager.TRIAGE_ORDER)
                .toList();
        Patient patient = choosePatient(candidates);
        if (patient == null) {
            return;
        }

        List<Doctor> availableDoctors = hospitalService.getDoctors().stream()
                .filter(Doctor::isAvailable)
                .toList();
        Doctor doctor = chooseDoctor(availableDoctors);
        if (doctor == null) {
            return;
        }

        List<Bed> availableBeds = hospitalService.getBeds().stream()
                .filter(Bed::isAvailable)
                .sorted(Comparator.comparingInt(bed -> bedPreference(patient, bed)))
                .toList();
        Bed bed = chooseBed(availableBeds, patient);
        if (bed == null) {
            return;
        }

        ui.table("ADMISSION CONFIRMATION", List.of("Patient", "Severity", "Doctor", "Bed", "Department"), List.of(
                List.of(patient.getPatientId() + " - " + patient.getName(), ui.severity(patient.getEmergencyLevel()),
                        doctor.getDoctorId() + " - " + doctor.getName(), bed.getBedId(), bed.getDepartmentName())
        ));
        if (!ui.confirm("Confirm admission")) {
            ui.warning("Admission cancelled; no resources were changed.");
            return;
        }

        Admission admission = hospitalService.admitPatient(
                patient.getPatientId(), doctor.getDoctorId(), bed.getBedId());
        ui.success("Patient admitted. Admission reference: " + admission.getAdmissionId());
    }

    private Patient choosePatient(List<Patient> patients) {
        if (patients.isEmpty()) {
            showEmpty("There are no eligible waiting patients to admit.");
            return null;
        }
        List<List<String>> rows = new ArrayList<>();
        for (int index = 0; index < patients.size(); index++) {
            Patient patient = patients.get(index);
            rows.add(List.of(Integer.toString(index + 1), patient.getPatientId(), patient.getName(),
                    ui.severity(patient.getEmergencyLevel()), waitingTime(patient)));
        }
        ui.table("ELIGIBLE PATIENTS", List.of("#", "Patient ID", "Name", "Severity", "Waiting"), rows);
        int selection = ui.integer("Patient number (0 to cancel): ", 0, patients.size());
        return selection == 0 ? null : patients.get(selection - 1);
    }

    private Doctor chooseDoctor(List<Doctor> doctors) {
        if (doctors.isEmpty()) {
            showEmpty("No doctors are currently available.");
            return null;
        }
        List<List<String>> rows = new ArrayList<>();
        for (int index = 0; index < doctors.size(); index++) {
            Doctor doctor = doctors.get(index);
            rows.add(List.of(Integer.toString(index + 1), doctor.getDoctorId(), doctor.getName(),
                    doctor.getSpecialization()));
        }
        ui.table("AVAILABLE DOCTORS", List.of("#", "Doctor ID", "Name", "Specialization"), rows);
        int selection = ui.integer("Doctor number (0 to cancel): ", 0, doctors.size());
        return selection == 0 ? null : doctors.get(selection - 1);
    }

    private Bed chooseBed(List<Bed> beds, Patient patient) {
        if (beds.isEmpty()) {
            showEmpty("No available beds. The admission was not started.");
            return null;
        }
        String preference = preferredDepartment(patient);
        List<List<String>> rows = new ArrayList<>();
        for (int index = 0; index < beds.size(); index++) {
            Bed bed = beds.get(index);
            rows.add(List.of(Integer.toString(index + 1), bed.getBedId(), bed.getDepartmentName(),
                    bedPreference(patient, bed) == 0 ? "PREFERRED" : "Available"));
        }
        ui.table("AVAILABLE BEDS", List.of("#", "Bed ID", "Department", "Recommendation"), rows);
        if (preference != null) {
            ui.footer("Recommended for " + patient.getEmergencyLevel() + ": " + preference
                    + " (other available beds remain selectable).");
        }
        int selection = ui.integer("Bed number (0 to cancel): ", 0, beds.size());
        return selection == 0 ? null : beds.get(selection - 1);
    }

    private int bedPreference(Patient patient, Bed bed) {
        String preferred = preferredDepartment(patient);
        return preferred == null || bed.getDepartmentName().toLowerCase(Locale.ROOT).contains(preferred.toLowerCase(Locale.ROOT))
                ? 0 : 1;
    }

    private String preferredDepartment(Patient patient) {
        return switch (patient.getEmergencyLevel()) {
            case CRITICAL -> "ICU";
            case URGENT -> "Emergency";
            case NORMAL -> null;
        };
    }

    private void dischargePatientFlow() throws InterruptedException {
        ui.header("PATIENT DISCHARGE", "Release assigned doctor and bed after confirmation");
        List<Admission> activeAdmissions = hospitalService.getActiveAdmissions();
        if (activeAdmissions.isEmpty()) {
            showEmpty("There are no active admissions to discharge.");
            return;
        }
        Map<String, Patient> patients = hospitalService.getPatients().stream()
                .collect(Collectors.toMap(Patient::getPatientId, patient -> patient, (first, ignored) -> first));
        List<List<String>> rows = new ArrayList<>();
        for (int index = 0; index < activeAdmissions.size(); index++) {
            Admission admission = activeAdmissions.get(index);
            Patient patient = patients.get(admission.getPatientId());
            rows.add(List.of(
                    Integer.toString(index + 1),
                    admission.getPatientId(),
                    patient == null ? "Unknown" : patient.getName(),
                    admission.getDoctorId(),
                    admission.getBedId(),
                    ui.severity(admission.getEmergencyLevel())));
        }
        ui.table("ACTIVE ADMISSIONS", List.of("#", "Patient ID", "Patient", "Doctor", "Bed", "Severity"), rows);
        int selection = ui.integer("Admission number (0 to cancel): ", 0, activeAdmissions.size());
        if (selection == 0) {
            return;
        }
        Admission selected = activeAdmissions.get(selection - 1);
        Patient patient = patients.get(selected.getPatientId());
        String name = patient == null ? selected.getPatientId() : patient.getName();
        if (!ui.confirm("Discharge " + selected.getPatientId() + " - " + name)) {
            ui.warning("Discharge cancelled; no resources were changed.");
            return;
        }
        hospitalService.dischargePatient(selected.getPatientId());
        ui.success("Patient discharged. Doctor and bed availability have been updated.");
    }

    private void showAnalytics() {
        HospitalAnalytics.Overview overview = hospitalService.getAnalytics();
        long total = overview.getTotalPatients();
        ui.header("HOSPITAL ANALYTICS", "Current patient acuity and resource utilization");
        ui.table("PATIENT DISTRIBUTION", List.of("Measure", "Patients", "Share"), List.of(
                List.of("Total registered", Long.toString(total), "100.0%"),
                List.of("Critical", Long.toString(overview.getCriticalPatients()), percentage(overview.getCriticalPatients(), total)),
                List.of("Urgent", Long.toString(overview.getUrgentPatients()), percentage(overview.getUrgentPatients(), total)),
                List.of("Normal", Long.toString(overview.getNormalPatients()), percentage(overview.getNormalPatients(), total)),
                List.of("Average wait (waiting patients)", String.format(Locale.ROOT, "%.1f min", overview.getAverageWaitingMinutes()), "-")
        ));
        double occupancy = overview.getBedOccupancyRate();
        ui.table("BED OCCUPANCY", List.of("Occupied", "Available", "Utilization"), List.of(
                List.of(Long.toString(overview.getOccupiedBeds()), Long.toString(overview.getAvailableBeds()),
                        ui.progressBar(occupancy, 14))
        ));
        ui.table("ADMISSION ACTIVITY", List.of("Active admissions", "Completed discharges"), List.of(
                List.of(Long.toString(overview.getTotalAdmissions()), Long.toString(overview.getTotalDischarges()))
        ));
        ui.footer("Wait time is measured from patient arrival to now for patients not yet admitted.");
    }

    private void showAuditLog() {
        ui.header("ADMISSION / DISCHARGE AUDIT", "Chronological record of resource assignment and release");
        List<AuditLogEntry> entries = hospitalService.getAuditLog();
        if (entries.isEmpty()) {
            showEmpty("No admission or discharge events have been recorded.");
            return;
        }
        ui.table("RECENT EVENTS", List.of("Time", "Action", "Patient ID", "Patient", "Doctor", "Bed"), entries.stream()
                .map(entry -> List.of(
                        entry.occurredAt().format(TIMESTAMP_FORMAT),
                        entry.action(),
                        entry.patientId(),
                        entry.patientName(),
                        safe(entry.doctorId()),
                        safe(entry.bedId())
                ))
                .toList());
    }

    private void exportReport() {
        String configuredPath = ui.optionalText("CSV path [reports/codered_summary.csv]: ");
        Path exportPath;
        try {
            exportPath = configuredPath.isBlank()
                    ? Path.of("reports", "codered_summary.csv")
                    : Path.of(configuredPath);
            hospitalService.exportAnalytics(exportPath);
            ui.success("Analytics CSV exported to " + exportPath.toAbsolutePath().normalize());
        } catch (InvalidPathException | IOException e) {
            ui.error("CSV export failed: " + e.getMessage());
        }
    }

    private boolean patientSearchMatches(Patient patient, String query) {
        return contains(patient.getPatientId(), query)
                || contains(patient.getName(), query)
                || contains(patient.getContact(), query)
                || contains(patient.getSymptoms(), query);
    }

    private boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private String percentage(long value, long total) {
        return String.format(Locale.ROOT, "%.1f%%", total == 0 ? 0.0 : value * 100.0 / total);
    }

    private String waitingTime(Patient patient) {
        long minutes = Math.max(0, Duration.between(
                Instant.ofEpochMilli(patient.getArrivalTimeMillis()), Instant.now()).toMinutes());
        long hours = minutes / 60;
        long remainingMinutes = minutes % 60;
        return hours == 0 ? remainingMinutes + "m" : hours + "h " + remainingMinutes + "m";
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private void showEmpty(String message) {
        ui.warning(message);
    }
}
