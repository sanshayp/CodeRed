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
                    int choice = readMainCommand();
                    if (choice == -1) {
                        continue;
                    }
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
                        case 11 -> patientHistoryFlow();
                        case 12 -> showEmergencySummary();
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

    private int readMainCommand() throws InterruptedException {
        while (true) {
            String input = ui.prompt("Command [0-9, 11, 12] (or type 'admit', 'find <name>'): ");
            if (input == null) {
                throw new ConsoleUI.InputClosedException();
            }
            String lower = input.toLowerCase(Locale.ROOT);
            if (lower.equals("admit")) {
                admitPatientFlow();
                return -1;
            }
            if (lower.startsWith("admit ")) {
                String patientId = input.substring(6).trim();
                if (patientId.isEmpty()) {
                    ui.warning("Specify a patient ID, e.g. 'admit P-001'.");
                    continue;
                }
                admitPatientById(patientId);
                return -1;
            }
            if (lower.equals("find") || lower.startsWith("find ")) {
                String query = input.length() > 4 ? input.substring(4).trim() : "";
                if (query.isEmpty()) {
                    searchPatientsMenu();
                } else {
                    String normalized = query.toLowerCase(Locale.ROOT);
                    showPatients(hospitalService.getPatients().stream()
                            .filter(patient -> patientSearchMatches(patient, normalized))
                            .toList());
                }
                return -1;
            }
            try {
                int value = Integer.parseInt(input);
                if ((value >= 0 && value <= 9) || value == 11 || value == 12) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // Validation feedback is provided below.
            }
            ui.warning("Enter a whole number from 0 to 9 (or 11, 12), 'admit', or 'find <name>'.");
        }
    }

    private void showDashboard() {
        List<Doctor> doctors = hospitalService.getDoctors();
        List<Bed> beds = hospitalService.getBeds();
        List<Admission> activeAdmissions = hospitalService.getActiveAdmissions();
        List<Patient> waitingPatients = hospitalService.getTriageQueue();

        long waiting = waitingPatients.size();
        long critical = waitingPatients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.CRITICAL)
                .count();
        long occupiedBeds = beds.stream().filter(bed -> bed.getStatus() == BedStatus.OCCUPIED).count();
        long availableBeds = beds.stream().filter(Bed::isAvailable).count();
        double bedOccupiedPct = beds.isEmpty() ? 0.0 : (occupiedBeds * 100.0) / beds.size();
        long busyDoctors = doctors.stream().filter(doctor -> !doctor.isAvailable()).count();
        long availableDoctors = doctors.size() - busyDoctors;
        double doctorBusyPct = doctors.isEmpty() ? 0.0 : (busyDoctors * 100.0) / doctors.size();

        boolean dbConnected = hospitalService.isDatabaseConnected();
        ui.dashboardBanner(
                "CODERED // EMERGENCY OPERATIONS",
                dbConnected ? "DB: CONNECTED (MySQL)" : "DB: IN-MEMORY",
                dbConnected
        );

        ui.kpiCards(List.of(
                new ConsoleUI.KpiCard(
                        "TRIAGE QUEUE",
                        Long.toString(waiting),
                        ConsoleUI.Tone.CYAN,
                        activeAdmissions.size() + " in beds",
                        ConsoleUI.Tone.GRAY
                ),
                new ConsoleUI.KpiCard(
                        "CRITICAL CASES",
                        "[ " + critical + " ]",
                        critical > 0 ? ConsoleUI.Tone.RED : ConsoleUI.Tone.GREEN,
                        critical > 0 ? "!! IMMEDIATE" : "ALL CLEAR",
                        critical > 0 ? ConsoleUI.Tone.RED : ConsoleUI.Tone.GREEN
                ),
                new ConsoleUI.KpiCard(
                        "BEDS OCCUPIED",
                        occupiedBeds + " / " + beds.size(),
                        availableBeds > 0 ? ConsoleUI.Tone.GREEN : ConsoleUI.Tone.RED,
                        ui.blockBar(bedOccupiedPct, 8),
                        availableBeds > 0 ? ConsoleUI.Tone.GREEN : ConsoleUI.Tone.RED
                ),
                new ConsoleUI.KpiCard(
                        "DOCTORS BUSY",
                        busyDoctors + " / " + doctors.size(),
                        availableDoctors > 0 ? ConsoleUI.Tone.GREEN : ConsoleUI.Tone.RED,
                        ui.blockBar(doctorBusyPct, 8),
                        availableDoctors > 0 ? ConsoleUI.Tone.GREEN : ConsoleUI.Tone.RED
                )
        ));

        System.out.println();
        if (availableBeds == 0 && critical > 0) {
            ui.alert("BOTTLENECK: " + critical + " critical waiting & 0 beds free — Discharge [6] to free bed");
        } else if (availableBeds == 0 && waiting > 0) {
            ui.alert("BOTTLENECK: 0 beds free & " + waiting + " waiting — Discharge [6] to free bed");
        } else if (critical > 0) {
            ui.alert("ALERT: " + critical + " critical patient(s) waiting — Admit [5] or type 'admit'");
        }

        ui.commandGrid("LIVE OPERATIONS DASHBOARD");
    }

    private void patientRegistry() {
        boolean keepBrowsing = true;
        while (keepBrowsing) {
            ui.header("PATIENT REGISTRY", "Search records, apply filters, or inspect a patient");
            ui.menu("REGISTRY ACTION", List.of(
                    "1. View all patients",
                    "2. Search patients",
                    "3. Filter by severity and care status",
                    "4. Patient details",
                    "5. Register a patient",
                    "0. Back to dashboard"
            ));
            int choice = ui.integer("Select an option: ", 0, 5);
            switch (choice) {
                case 0 -> keepBrowsing = false;
                case 1 -> showPatients(hospitalService.getPatients());
                case 2 -> searchPatientsMenu();
                case 3 -> filterPatients();
                case 4 -> {
                    List<Patient> patients = hospitalService.getPatients();
                    if (patients.isEmpty()) {
                        showEmpty("No patient records are available.");
                        break;
                    }
                    showPatientOptionTable("AVAILABLE PATIENTS", patients, false);
                    String selection = readSelectionOrQuery("Enter # or Patient ID (0 to back): ",
                            patients.stream().map(Patient::getPatientId).toList());
                    if (selection != null) {
                        showPatientDetails(selection);
                    }
                }
                case 5 -> registerPatientFlow();
                default -> throw new IllegalStateException("Unexpected registry choice: " + choice);
            }
        }
    }

    private void searchPatientsMenu() {
        while (true) {
            ui.header("PATIENT SEARCH", "What would you like to search by?");
            ui.menu("SEARCH CATEGORY", List.of(
                    "[1] Search by Patient ID",
                    "[2] Search by Name",
                    "[3] Search by Contact Number",
                    "[4] Search by Symptoms",
                    "[5] Search by Severity",
                    "[6] Search by Care Status",
                    "[7] Universal Search (ID, Name, Contact, Symptoms)",
                    "[0] Back"
            ));
            int choice = ui.integer("Select search category: ", 0, 7);
            if (choice == 0) {
                return;
            }
            List<Patient> patients = hospitalService.getPatients();
            if (patients.isEmpty()) {
                showEmpty("No patient records are available.");
                return;
            }
            List<Patient> matches = switch (choice) {
                case 1 -> {
                    showPatientOptionTable("AVAILABLE PATIENT IDS", patients, false);
                    String query = readSelectionOrQuery("Enter # or Patient ID (0 to back): ",
                            patients.stream().map(Patient::getPatientId).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getPatientId(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                case 2 -> {
                    showPatientOptionTable("AVAILABLE PATIENT NAMES", patients, true);
                    String query = readSelectionOrQuery("Enter # or Patient name (0 to back): ",
                            patients.stream().map(Patient::getName).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getName(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                case 3 -> {
                    List<Patient> withContacts = patients.stream()
                            .filter(p -> p.getContact() != null && !p.getContact().isBlank())
                            .toList();
                    if (!withContacts.isEmpty()) {
                        ui.table("AVAILABLE CONTACTS", List.of("#", "Contact", "Patient ID", "Name"),
                                withContacts.stream().map(p -> List.of(
                                        Integer.toString(withContacts.indexOf(p) + 1),
                                        p.getContact(),
                                        p.getPatientId(),
                                        p.getName()
                                )).toList());
                    }
                    String query = readSelectionOrQuery("Enter # or Contact number (0 to back): ",
                            withContacts.stream().map(Patient::getContact).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getContact(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                case 4 -> {
                    List<String> distinctSymptoms = patients.stream()
                            .map(Patient::getSymptoms)
                            .filter(s -> s != null && !s.isBlank())
                            .distinct()
                            .toList();
                    if (!distinctSymptoms.isEmpty()) {
                        ui.table("AVAILABLE SYMPTOMS", List.of("#", "Symptoms", "Patients"),
                                distinctSymptoms.stream().map(s -> List.of(
                                        Integer.toString(distinctSymptoms.indexOf(s) + 1),
                                        s,
                                        Long.toString(patients.stream().filter(p -> s.equals(p.getSymptoms())).count())
                                )).toList());
                    }
                    String query = readSelectionOrQuery("Enter # or Symptoms (0 to back): ", distinctSymptoms);
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getSymptoms(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                case 5 -> {
                    long criticalCount = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.CRITICAL).count();
                    long urgentCount = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.URGENT).count();
                    long normalCount = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.NORMAL).count();
                    ui.menu("SELECT SEVERITY", List.of(
                            "1. CRITICAL (" + criticalCount + ")",
                            "2. URGENT (" + urgentCount + ")",
                            "3. NORMAL (" + normalCount + ")",
                            "0. Back"
                    ));
                    int sev = ui.integer("Severity [0-3]: ", 0, 3);
                    if (sev == 0) {
                        yield null;
                    }
                    EmergencyLevel level = switch (sev) {
                        case 1 -> EmergencyLevel.CRITICAL;
                        case 2 -> EmergencyLevel.URGENT;
                        default -> EmergencyLevel.NORMAL;
                    };
                    yield patients.stream().filter(p -> p.getEmergencyLevel() == level).toList();
                }
                case 6 -> {
                    long waitingCount = patients.stream().filter(p -> "WAITING".equals(patientStatus(p))).count();
                    long admittedCount = patients.stream().filter(Patient::isAdmitted).count();
                    long dischargedCount = patients.stream().filter(p -> "DISCHARGED".equals(patientStatus(p))).count();
                    ui.menu("SELECT CARE STATUS", List.of(
                            "1. WAITING (" + waitingCount + ")",
                            "2. ADMITTED (" + admittedCount + ")",
                            "3. DISCHARGED (" + dischargedCount + ")",
                            "0. Back"
                    ));
                    int status = ui.integer("Care status [0-3]: ", 0, 3);
                    if (status == 0) {
                        yield null;
                    }
                    yield patients.stream().filter(p -> switch (status) {
                        case 1 -> "WAITING".equals(patientStatus(p));
                        case 2 -> p.isAdmitted();
                        default -> "DISCHARGED".equals(patientStatus(p));
                    }).toList();
                }
                case 7 -> {
                    ui.table("AVAILABLE PATIENTS", List.of("#", "Patient ID", "Name", "Contact", "Symptoms"),
                            patients.stream().map(p -> List.of(
                                    Integer.toString(patients.indexOf(p) + 1),
                                    p.getPatientId(),
                                    p.getName(),
                                    safe(p.getContact()),
                                    safe(p.getSymptoms())
                            )).toList());
                    String query = readSelectionOrQuery("Enter # or search term (0 to back): ",
                            patients.stream().map(Patient::getPatientId).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> patientSearchMatches(p, query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                default -> null;
            };
            if (matches != null) {
                showPatients(matches);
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
            filter = filter.and(patient -> "WAITING".equals(patientStatus(patient)));
        } else if (statusChoice == 2) {
            filter = filter.and(Patient::isAdmitted);
        } else if (statusChoice == 3) {
            filter = filter.and(patient -> "DISCHARGED".equals(patientStatus(patient)));
        }
        showPatients(patients.stream().filter(filter).toList());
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
                        "WAITING".equals(patientStatus(patient)) ? waitingTime(patient) : "-"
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
                List.of("Waiting time", "WAITING".equals(patientStatus(patient)) ? waitingTime(patient) : "-")
        ));
        List<Admission> admissions = hospitalService.getActiveAdmissions().stream()
                .filter(admission -> admission.getPatientId().equals(patient.getPatientId()))
                .toList();
        if (!admissions.isEmpty()) {
            Admission admission = admissions.get(0);
            ui.table("ACTIVE ADMISSION", List.of("Admission ID", "Doctor", "Bed", "Admitted at"), List.of(
                    List.of(admission.getAdmissionId(), admission.getDoctorId(), admission.getBedId(),
                            admission.getAdmittedAt().format(TIMESTAMP_FORMAT))
            ));
        }
    }

    private void showTriageQueue() {
        ui.header("TRIAGE QUEUE", "Highest acuity first; equal severity ordered by arrival");
        List<Patient> waiting = hospitalService.getTriageQueue().stream()
                .filter(patient -> !patient.isAdmitted())
                .sorted(Comparator.comparingInt((Patient patient) -> patient.getEmergencyLevel().getPriorityRank())
                        .thenComparingLong(Patient::getArrivalTimeMillis)
                        .thenComparingLong(Patient::getArrivalSequence))
                .toList();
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
            doctors = searchDoctors(doctors);
            if (doctors == null) {
                return;
            }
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
                "4. Filter by department",
                "5. Search beds"
        ));
        int choice = ui.integer("Select an option: ", 0, 5);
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
        } else if (choice == 5) {
            beds = searchBeds(beds);
            if (beds == null) {
                return;
            }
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
                .sorted(Comparator.comparingInt((Patient patient) -> patient.getEmergencyLevel().getPriorityRank())
                        .thenComparingLong(Patient::getArrivalTimeMillis))
                .toList();
        Patient patient = choosePatient(candidates);
        if (patient == null) {
            return;
        }
        completeAdmissionFor(patient);
    }

    private void admitPatientById(String patientId) throws InterruptedException {
        Patient patient = hospitalService.getPatients().stream()
                .filter(candidate -> candidate.getPatientId().equalsIgnoreCase(patientId))
                .findFirst()
                .orElse(null);
        if (patient == null) {
            ui.error("Patient not found: " + patientId);
            return;
        }
        if (patient.isAdmitted()) {
            ui.warning("Patient " + patient.getPatientId() + " is already admitted.");
            return;
        }
        ui.header("PATIENT ADMISSION", "Quick admission for " + patient.getPatientId() + " - " + patient.getName());
        completeAdmissionFor(patient);
    }

    private void completeAdmissionFor(Patient patient) throws InterruptedException {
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
        ui.table("ELIGIBLE PATIENTS", List.of("#", "Patient ID", "Name", "Severity", "Waiting"), patients.stream()
                .map(patient -> List.of(Integer.toString(patients.indexOf(patient) + 1), patient.getPatientId(),
                        patient.getName(), ui.severity(patient.getEmergencyLevel()), waitingTime(patient)))
                .toList());
        int selection = ui.integer("Patient number (0 to cancel): ", 0, patients.size());
        return selection == 0 ? null : patients.get(selection - 1);
    }

    private Doctor chooseDoctor(List<Doctor> doctors) {
        if (doctors.isEmpty()) {
            showEmpty("No doctors are currently available.");
            return null;
        }
        ui.table("AVAILABLE DOCTORS", List.of("#", "Doctor ID", "Name", "Specialization"), doctors.stream()
                .map(doctor -> List.of(Integer.toString(doctors.indexOf(doctor) + 1), doctor.getDoctorId(),
                        doctor.getName(), doctor.getSpecialization()))
                .toList());
        int selection = ui.integer("Doctor number (0 to cancel): ", 0, doctors.size());
        return selection == 0 ? null : doctors.get(selection - 1);
    }

    private Bed chooseBed(List<Bed> beds, Patient patient) {
        if (beds.isEmpty()) {
            showEmpty("No available beds. The admission was not started.");
            return null;
        }
        String preference = preferredDepartment(patient);
        ui.table("AVAILABLE BEDS", List.of("#", "Bed ID", "Department", "Recommendation"), beds.stream()
                .map(bed -> List.of(Integer.toString(beds.indexOf(bed) + 1), bed.getBedId(),
                        bed.getDepartmentName(), bedPreference(patient, bed) == 0 ? "PREFERRED" : "Available"))
                .toList());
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
        ui.table("ACTIVE ADMISSIONS", List.of("#", "Patient ID", "Patient", "Doctor", "Bed", "Severity"), activeAdmissions.stream()
                .map(admission -> {
                    Patient patient = patients.get(admission.getPatientId());
                    return List.of(
                            Integer.toString(activeAdmissions.indexOf(admission) + 1),
                            admission.getPatientId(),
                            patient == null ? "Unknown" : patient.getName(),
                            admission.getDoctorId(),
                            admission.getBedId(),
                            ui.severity(admission.getEmergencyLevel())
                    );
                })
                .toList());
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

    private List<Doctor> searchDoctors(List<Doctor> doctors) {
        ui.menu("DOCTOR SEARCH", List.of(
                "[1] Search by Doctor ID",
                "[2] Search by Name",
                "[3] Search by Specialization",
                "[4] Universal Search (ID, Name, Specialization)",
                "[0] Back"
        ));
        int category = ui.integer("Select search category: ", 0, 4);
        if (category == 0) {
            return null;
        }
        return switch (category) {
            case 1 -> {
                ui.table("AVAILABLE DOCTORS", List.of("#", "Doctor ID", "Name", "Availability"),
                        doctors.stream().map(d -> List.of(
                                Integer.toString(doctors.indexOf(d) + 1),
                                d.getDoctorId(),
                                d.getName(),
                                ui.availability(d.isAvailable())
                        )).toList());
                String query = readSelectionOrQuery("Enter # or Doctor ID (0 to back): ",
                        doctors.stream().map(Doctor::getDoctorId).toList());
                yield query == null ? null : doctors.stream()
                        .filter(d -> contains(d.getDoctorId(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            case 2 -> {
                ui.table("AVAILABLE DOCTORS", List.of("#", "Name", "Doctor ID", "Specialization"),
                        doctors.stream().map(d -> List.of(
                                Integer.toString(doctors.indexOf(d) + 1),
                                d.getName(),
                                d.getDoctorId(),
                                d.getSpecialization()
                        )).toList());
                String query = readSelectionOrQuery("Enter # or Doctor name (0 to back): ",
                        doctors.stream().map(Doctor::getName).toList());
                yield query == null ? null : doctors.stream()
                        .filter(d -> contains(d.getName(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            case 3 -> {
                List<String> specs = doctors.stream()
                        .map(Doctor::getSpecialization)
                        .filter(s -> s != null && !s.isBlank())
                        .distinct()
                        .toList();
                ui.table("AVAILABLE SPECIALIZATIONS", List.of("#", "Specialization", "Doctors"),
                        specs.stream().map(s -> List.of(
                                Integer.toString(specs.indexOf(s) + 1),
                                s,
                                Long.toString(doctors.stream().filter(d -> s.equals(d.getSpecialization())).count())
                        )).toList());
                String query = readSelectionOrQuery("Enter # or Specialization (0 to back): ", specs);
                yield query == null ? null : doctors.stream()
                        .filter(d -> contains(d.getSpecialization(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            default -> {
                ui.table("AVAILABLE DOCTORS", List.of("#", "Doctor ID", "Name", "Specialization"),
                        doctors.stream().map(d -> List.of(
                                Integer.toString(doctors.indexOf(d) + 1),
                                d.getDoctorId(),
                                d.getName(),
                                d.getSpecialization()
                        )).toList());
                String query = readSelectionOrQuery("Enter # or search term (0 to back): ",
                        doctors.stream().map(Doctor::getDoctorId).toList());
                yield query == null ? null : doctors.stream().filter(d ->
                        contains(d.getDoctorId(), query.toLowerCase(Locale.ROOT))
                                || contains(d.getName(), query.toLowerCase(Locale.ROOT))
                                || contains(d.getSpecialization(), query.toLowerCase(Locale.ROOT))).toList();
            }
        };
    }

    private List<Bed> searchBeds(List<Bed> beds) {
        ui.menu("BED SEARCH", List.of(
                "[1] Search by Bed ID",
                "[2] Search by Department",
                "[3] Search by Assigned Patient ID",
                "[4] Search by Bed Status",
                "[0] Back"
        ));
        int category = ui.integer("Select search category: ", 0, 4);
        if (category == 0) {
            return null;
        }
        if (category == 4) {
            long avail = beds.stream().filter(b -> b.getStatus() == BedStatus.AVAILABLE).count();
            long occ = beds.stream().filter(b -> b.getStatus() == BedStatus.OCCUPIED).count();
            long clean = beds.stream().filter(b -> b.getStatus() == BedStatus.CLEANING).count();
            ui.menu("SELECT BED STATUS", List.of(
                    "1. AVAILABLE (" + avail + ")",
                    "2. OCCUPIED (" + occ + ")",
                    "3. CLEANING (" + clean + ")",
                    "0. Back"
            ));
            int statusChoice = ui.integer("Status [0-3]: ", 0, 3);
            if (statusChoice == 0) {
                return null;
            }
            BedStatus status = switch (statusChoice) {
                case 1 -> BedStatus.AVAILABLE;
                case 2 -> BedStatus.OCCUPIED;
                default -> BedStatus.CLEANING;
            };
            return beds.stream().filter(b -> b.getStatus() == status).toList();
        }
        return switch (category) {
            case 1 -> {
                ui.table("AVAILABLE BEDS", List.of("#", "Bed ID", "Department", "Status"),
                        beds.stream().map(b -> List.of(
                                Integer.toString(beds.indexOf(b) + 1),
                                b.getBedId(),
                                b.getDepartmentName(),
                                ui.bedStatus(b.getStatus())
                        )).toList());
                String query = readSelectionOrQuery("Enter # or Bed ID (0 to back): ",
                        beds.stream().map(Bed::getBedId).toList());
                yield query == null ? null : beds.stream()
                        .filter(b -> contains(b.getBedId(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            case 2 -> {
                List<String> depts = beds.stream()
                        .map(Bed::getDepartmentName)
                        .filter(d -> d != null && !d.isBlank())
                        .distinct()
                        .toList();
                ui.table("AVAILABLE DEPARTMENTS", List.of("#", "Department", "Beds"),
                        depts.stream().map(d -> List.of(
                                Integer.toString(depts.indexOf(d) + 1),
                                d,
                                Long.toString(beds.stream().filter(b -> d.equals(b.getDepartmentName())).count())
                        )).toList());
                String query = readSelectionOrQuery("Enter # or Department (0 to back): ", depts);
                yield query == null ? null : beds.stream()
                        .filter(b -> contains(b.getDepartmentName(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            case 3 -> {
                List<Bed> assigned = beds.stream()
                        .filter(b -> b.getPatientId() != null && !b.getPatientId().isBlank())
                        .toList();
                if (!assigned.isEmpty()) {
                    ui.table("ASSIGNED BEDS", List.of("#", "Patient ID", "Bed ID", "Department"),
                            assigned.stream().map(b -> List.of(
                                    Integer.toString(assigned.indexOf(b) + 1),
                                    b.getPatientId(),
                                    b.getBedId(),
                                    b.getDepartmentName()
                            )).toList());
                }
                String query = readSelectionOrQuery("Enter # or Patient ID (0 to back): ",
                        assigned.stream().map(Bed::getPatientId).toList());
                yield query == null ? null : beds.stream()
                        .filter(b -> contains(b.getPatientId(), query.toLowerCase(Locale.ROOT)))
                        .toList();
            }
            default -> List.of();
        };
    }

    private void patientHistoryFlow() {
        while (true) {
            ui.header("PATIENT HISTORY", "Admissions, discharges, assigned resources, and audit events");
            ui.menu("SEARCH PATIENT HISTORY BY", List.of(
                    "[1] Search by Patient ID",
                    "[2] Search by Name",
                    "[0] Back to dashboard"
            ));
            int choice = ui.integer("Select search category: ", 0, 2);
            if (choice == 0) {
                return;
            }
            List<Patient> patients = hospitalService.getPatients();
            if (patients.isEmpty()) {
                showEmpty("No patient records are available.");
                return;
            }
            List<Patient> matches = switch (choice) {
                case 1 -> {
                    showPatientOptionTable("AVAILABLE PATIENT IDS", patients, false);
                    String query = readSelectionOrQuery("Enter # or Patient ID (0 to back): ",
                            patients.stream().map(Patient::getPatientId).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getPatientId(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                case 2 -> {
                    showPatientOptionTable("AVAILABLE PATIENT NAMES", patients, true);
                    String query = readSelectionOrQuery("Enter # or Patient name (0 to back): ",
                            patients.stream().map(Patient::getName).toList());
                    yield query == null ? null : patients.stream()
                            .filter(p -> contains(p.getName(), query.toLowerCase(Locale.ROOT)))
                            .toList();
                }
                default -> List.of();
            };
            if (matches == null) {
                continue;
            }

            if (matches.isEmpty()) {
                showEmpty("No matching patient found.");
                continue;
            }

            Patient selected = matches.get(0);
            if (matches.size() > 1) {
                ui.table("MATCHING PATIENTS", List.of("#", "Patient ID", "Name", "Severity", "Status"), matches.stream()
                        .map(p -> List.of(
                                Integer.toString(matches.indexOf(p) + 1),
                                p.getPatientId(),
                                p.getName(),
                                ui.severity(p.getEmergencyLevel()),
                                patientStatus(p)
                        ))
                        .toList());
                int pick = ui.integer("Select patient number (0 to cancel): ", 0, matches.size());
                if (pick == 0) {
                    continue;
                }
                selected = matches.get(pick - 1);
            }

            showPatientHistory(selected);
        }
    }

    private void showPatientHistory(Patient patient) {
        ui.header("PATIENT HISTORY REPORT", patient.getPatientId() + " - " + patient.getName());
        ui.table("PATIENT SUMMARY", List.of("Field", "Value"), List.of(
                List.of("Patient ID", patient.getPatientId()),
                List.of("Name", patient.getName()),
                List.of("Age / Gender", patient.getAge() + " / " + patient.getGender()),
                List.of("Severity", ui.severity(patient.getEmergencyLevel())),
                List.of("Current Status", patientStatus(patient)),
                List.of("Symptoms", safe(patient.getSymptoms()))
        ));

        Map<String, Doctor> doctorsById = hospitalService.getDoctors().stream()
                .collect(Collectors.toMap(Doctor::getDoctorId, d -> d, (first, ignored) -> first));
        Map<String, Bed> bedsById = hospitalService.getBeds().stream()
                .collect(Collectors.toMap(Bed::getBedId, b -> b, (first, ignored) -> first));

        List<Admission> admissions = hospitalService.getAllAdmissions().stream()
                .filter(a -> a.getPatientId().equalsIgnoreCase(patient.getPatientId()))
                .sorted(Comparator.comparing(Admission::getAdmittedAt).reversed())
                .toList();

        if (admissions.isEmpty()) {
            showEmpty("No admission or discharge records found for " + patient.getPatientId() + ".");
        } else {
            ui.table("ADMISSION & DISCHARGE HISTORY",
                    List.of("Admission", "Doctor", "Bed", "Severity", "Admitted", "Discharged", "Status"),
                    admissions.stream().map(a -> {
                        Doctor d = doctorsById.get(a.getDoctorId());
                        Bed b = bedsById.get(a.getBedId());
                        String doctorLabel = d == null ? a.getDoctorId() : a.getDoctorId() + " (" + d.getName() + ")";
                        String bedLabel = b == null ? a.getBedId() : a.getBedId() + " (" + b.getDepartmentName() + ")";
                        return List.of(
                                a.getAdmissionId(),
                                doctorLabel,
                                bedLabel,
                                ui.severity(a.getEmergencyLevel()),
                                a.getAdmittedAt().format(TIMESTAMP_FORMAT),
                                a.getDischargedAt() == null ? "-" : a.getDischargedAt().format(TIMESTAMP_FORMAT),
                                a.isActive() ? "ACTIVE" : "DISCHARGED"
                        );
                    }).toList());
        }

        List<AuditLogEntry> auditEntries = hospitalService.getAuditLog().stream()
                .filter(e -> e.patientId().equalsIgnoreCase(patient.getPatientId()))
                .toList();
        if (auditEntries.isEmpty()) {
            showEmpty("No audit log entries found for " + patient.getPatientId() + ".");
        } else {
            ui.table("AUDIT LOG ENTRIES", List.of("Time", "Action", "Doctor", "Bed"), auditEntries.stream()
                    .map(e -> List.of(
                            e.occurredAt().format(TIMESTAMP_FORMAT),
                            e.action(),
                            safe(e.doctorId()),
                            safe(e.bedId())
                    ))
                    .toList());
        }
    }

    private void showEmergencySummary() {
        List<Patient> patients = hospitalService.getPatients();
        List<Admission> activeAdmissions = hospitalService.getActiveAdmissions();
        List<Bed> beds = hospitalService.getBeds();
        List<Doctor> doctors = hospitalService.getDoctors();

        List<Patient> waitingPatients = hospitalService.getTriageQueue();
        long waiting = waitingPatients.size();
        long criticalTotal = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.CRITICAL).count();
        long urgentTotal = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.URGENT).count();
        long normalTotal = patients.stream().filter(p -> p.getEmergencyLevel() == EmergencyLevel.NORMAL).count();
        long criticalWaiting = waitingPatients.stream()
                .filter(p -> p.getEmergencyLevel() == EmergencyLevel.CRITICAL)
                .count();

        long bedsAvailable = beds.stream().filter(Bed::isAvailable).count();
        long bedsOccupied = beds.stream().filter(b -> b.getStatus() == BedStatus.OCCUPIED).count();
        long bedsCleaning = beds.stream().filter(b -> b.getStatus() == BedStatus.CLEANING).count();

        long doctorsAvailable = doctors.stream().filter(Doctor::isAvailable).count();
        long doctorsBusy = doctors.size() - doctorsAvailable;

        ui.header("EMERGENCY SUMMARY", "Live snapshot of patients, beds, doctors, and critical load");
        ui.table("OPERATIONAL OVERVIEW", List.of("Category", "Metric", "Count"), List.of(
                List.of("Patients", "Total registered", Integer.toString(patients.size())),
                List.of("Patients", "Waiting in triage", Long.toString(waiting)),
                List.of("Patients", "Critical (total / waiting)", criticalTotal + " / " + criticalWaiting),
                List.of("Patients", "Urgent (total)", Long.toString(urgentTotal)),
                List.of("Patients", "Normal (total)", Long.toString(normalTotal)),
                List.of("Admissions", "Active admissions", Integer.toString(activeAdmissions.size())),
                List.of("Beds", "Available / Occupied / Cleaning",
                        bedsAvailable + " / " + bedsOccupied + " / " + bedsCleaning),
                List.of("Doctors", "Available / Busy", doctorsAvailable + " / " + doctorsBusy)
        ));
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

    /** Care status: an admitted patient wins, otherwise history marks a discharge. */
    private String patientStatus(Patient patient) {
        if (patient.isAdmitted()) {
            return "ADMITTED";
        }
        return hospitalService.hasAdmissionHistory(patient.getPatientId()) ? "DISCHARGED" : "WAITING";
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private void showPatientOptionTable(String title, List<Patient> patients, boolean nameFirst) {
        List<String> headers = nameFirst
                ? List.of("#", "Name", "Patient ID", "Status")
                : List.of("#", "Patient ID", "Name", "Status");
        List<List<String>> rows = new ArrayList<>();
        for (int index = 0; index < patients.size(); index++) {
            Patient patient = patients.get(index);
            String status = patientStatus(patient);
            rows.add(nameFirst
                    ? List.of(Integer.toString(index + 1), patient.getName(), patient.getPatientId(), status)
                    : List.of(Integer.toString(index + 1), patient.getPatientId(), patient.getName(), status));
        }
        ui.table(title, headers, rows);
    }

    private String readSelectionOrQuery(String prompt, List<String> optionValues) {
        String input = ui.requiredText(prompt);
        if ("0".equals(input)) {
            return null;
        }
        try {
            int index = Integer.parseInt(input);
            if (index >= 1 && index <= optionValues.size()) {
                return optionValues.get(index - 1);
            }
        } catch (NumberFormatException ignored) {
            // Treat non-numeric input as a search term.
        }
        return input;
    }

    private void showEmpty(String message) {
        ui.warning(message);
    }
}
