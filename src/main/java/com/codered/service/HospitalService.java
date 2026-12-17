package com.codered.service;

import com.codered.analytics.HospitalAnalytics;
import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.exception.BedUnavailableException;
import com.codered.exception.DoctorUnavailableException;
import com.codered.exception.ResourceNotFoundException;
import com.codered.model.Admission;
import com.codered.model.AuditLogEntry;
import com.codered.model.Bed;
import com.codered.model.Doctor;
import com.codered.model.MedicalRecord;
import com.codered.model.Patient;
import com.codered.model.TriageRecord;
import com.codered.model.VitalSignRecord;
import com.codered.repository.AdmissionRepository;
import com.codered.repository.AuditLogRepository;
import com.codered.repository.BedRepository;
import com.codered.repository.DatabaseInitializer;
import com.codered.repository.DoctorRepository;
import com.codered.repository.MedicalRecordRepository;
import com.codered.repository.PatientRepository;
import com.codered.repository.TriageRecordRepository;
import com.codered.repository.VitalSignRepository;
import com.codered.util.DatabaseConnectionManager;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import com.codered.util.SlaConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class HospitalService {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final BedRepository bedRepository;
    private final AdmissionRepository admissionRepository;
    private final AuditLogRepository auditLogRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final VitalSignRepository vitalSignRepository;
    private final TriageRecordRepository triageRecordRepository;
    private final TriageManager triageManager = new TriageManager();
    private final BedManager bedManager = new BedManager();
    private final Clock clock;
    private final SlaConfig slaConfig;

    public HospitalService() {
        this(new DatabaseConnectionManager(), Clock.systemDefaultZone(), SlaConfig.defaultConfig());
    }

    public HospitalService(DatabaseConnectionManager databaseConnectionManager) {
        this(databaseConnectionManager, Clock.systemDefaultZone(), SlaConfig.defaultConfig());
    }

    public HospitalService(DatabaseConnectionManager databaseConnectionManager, Clock clock) {
        this(databaseConnectionManager, clock, SlaConfig.defaultConfig());
    }

    public HospitalService(DatabaseConnectionManager databaseConnectionManager, Clock clock, SlaConfig slaConfig) {
        this.databaseConnectionManager = databaseConnectionManager;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        this.slaConfig = slaConfig != null ? slaConfig : SlaConfig.defaultConfig();
        this.patientRepository = new PatientRepository(databaseConnectionManager);
        this.doctorRepository = new DoctorRepository(databaseConnectionManager);
        this.bedRepository = new BedRepository(databaseConnectionManager);
        this.admissionRepository = new AdmissionRepository(databaseConnectionManager);
        this.auditLogRepository = new AuditLogRepository(databaseConnectionManager);
        this.medicalRecordRepository = new MedicalRecordRepository(databaseConnectionManager);
        this.vitalSignRepository = new VitalSignRepository(databaseConnectionManager);
        this.triageRecordRepository = new TriageRecordRepository(databaseConnectionManager);
        new DatabaseInitializer(databaseConnectionManager).initialize();
        seedInitialData();
        for (Bed bed : bedRepository.findAll()) {
            if (bedManager.findBedById(bed.getBedId()) == null) {
                bedManager.addBed(bed);
            }
        }
        List<Patient> waitingOnStartup = WaitTimeSlaMonitor.filterCurrentlyWaiting(
                patientRepository.findAll(), admissionRepository.findAll());
        for (Patient patient : waitingOnStartup) {
            triageManager.enqueuePatient(patient);
        }
    }

    public void seedInitialData() {
        if (doctorRepository.findAll().isEmpty()) {
            addDoctor("D-101", "Dr. Aisha Khan", "Emergency Medicine");
            addDoctor("D-102", "Dr. Samir Ali", "Trauma Surgery");
            addDoctor("D-103", "Dr. Nia Ahmed", "Cardiology");
        }

        if (bedRepository.findAll().isEmpty()) {
            addBed("B-201", "Emergency Ward");
            addBed("B-202", "Emergency Ward");
            addBed("B-203", "ICU");
            addBed("B-204", "Observation");
        }
    }

    public Patient registerPatient(String name, int age, Gender gender, String contact,
                                   String symptoms, EmergencyLevel emergencyLevel) {
        return registerPatient(name, age, gender, contact, symptoms, emergencyLevel, LocalDateTime.now(clock));
    }

    public Patient registerPatient(String name, int age, Gender gender, String contact,
                                   String symptoms, EmergencyLevel emergencyLevel, LocalDateTime registeredAt) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Patient name is required.");
        }
        if (gender == null) {
            throw new IllegalArgumentException("Patient gender is required.");
        }
        if (emergencyLevel == null) {
            throw new IllegalArgumentException("Initial emergency severity is required.");
        }
        LocalDateTime effectiveTime = registeredAt != null ? registeredAt : LocalDateTime.now(clock);
        try {
            return databaseConnectionManager.inTransaction(() -> {
                String patientId = "P-" + nextNumericId(
                        patientRepository.findAll().stream().map(Patient::getPatientId).toList(), "P-");
                Patient patient = new Patient(patientId, name.trim(), age, gender, contact, symptoms, emergencyLevel);
                patient.setArrivalTimeMillis(effectiveTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
                patientRepository.save(patient);

                String triageId = nextTriageId();
                triageRecordRepository.save(new TriageRecord(
                        triageId, patientId, null, emergencyLevel, "Initial triage assessment", null, effectiveTime));

                triageManager.enqueuePatient(patient);
                return patient;
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Patient registration was interrupted.", e);
        }
    }

    public Doctor addDoctor(String doctorId, String name, String specialization) {
        return addDoctor(doctorId, name, specialization, Doctor.DEFAULT_MAX_CAPACITY);
    }

    public Doctor addDoctor(String doctorId, String name, String specialization, int maxCapacity) {
        Doctor doctor = new Doctor(doctorId, name, specialization, maxCapacity);
        doctorRepository.save(doctor);
        return doctor;
    }

    public Bed addBed(String bedId, String departmentName) {
        Bed bed = new Bed(bedId, departmentName);
        bedRepository.save(bed);
        bedManager.addBed(bed);
        return bed;
    }

    public List<Patient> getPatients() {
        List<Patient> patients = patientRepository.findAll();
        for (Admission admission : getActiveAdmissions()) {
            patients.stream()
                    .filter(patient -> patient.getPatientId().equals(admission.getPatientId()))
                    .findFirst()
                    .ifPresent(patient -> {
                        patient.setAdmitted(true);
                        patient.setDoctorId(admission.getDoctorId());
                    });
        }
        return patients;
    }

    public List<Doctor> getDoctors() {
        List<Admission> activeAdmissions = getActiveAdmissions();
        List<Patient> patients = getPatients();
        Map<String, Set<String>> workloadByDoctor = new LinkedHashMap<>();

        for (Patient patient : patients) {
            if (patient.getDoctorId() != null && !patient.getDoctorId().isBlank()) {
                workloadByDoctor
                        .computeIfAbsent(patient.getDoctorId(), ignored -> new LinkedHashSet<>())
                        .add(patient.getPatientId());
            }
        }
        for (Admission admission : activeAdmissions) {
            workloadByDoctor
                    .computeIfAbsent(admission.getDoctorId(), ignored -> new LinkedHashSet<>())
                    .add(admission.getPatientId());
        }

        List<String> admittedDoctorIds = activeAdmissions.stream()
                .map(Admission::getDoctorId)
                .toList();
        List<Doctor> doctors = doctorRepository.findAll();
        for (Doctor doctor : doctors) {
            Set<String> assigned = workloadByDoctor.getOrDefault(doctor.getDoctorId(), Set.of());
            doctor.replaceAssignedPatients(new ArrayList<>(assigned));
            if (!doctor.isOnDuty() || admittedDoctorIds.contains(doctor.getDoctorId())) {
                doctor.setAvailable(false);
            }
        }
        return doctors;
    }

    public List<Bed> getBeds() {
        for (Admission admission : getActiveAdmissions()) {
            Bed bed = bedManager.findBedById(admission.getBedId());
            if (bed != null) {
                bed.setStatus(BedStatus.OCCUPIED);
                bed.setPatientId(admission.getPatientId());
            }
        }
        return bedManager.getBeds();
    }

    public List<Patient> getTriageQueue() {
        return WaitTimeSlaMonitor.filterCurrentlyWaiting(getPatients(), admissionRepository.findAll()).stream()
                .sorted(TriageManager.TRIAGE_ORDER)
                .toList();
    }

    public List<WaitTimeSlaMonitor.PatientSlaStatus> getWaitingSlaStatuses() {
        return WaitTimeSlaMonitor.summarize(
                        getPatients(), admissionRepository.findAll(), slaConfig, clock.instant())
                .waitingStatuses().stream()
                .sorted(WaitTimeSlaMonitor.queueOrderComparator())
                .toList();
    }

    public WaitTimeSlaMonitor.SlaSummary getSlaSummary() {
        return WaitTimeSlaMonitor.summarize(
                getPatients(), admissionRepository.findAll(), slaConfig, clock.instant());
    }

    public WaitTimeSlaMonitor.PatientSlaStatus evaluatePatientSla(Patient patient) {
        return WaitTimeSlaMonitor.evaluatePatient(patient, slaConfig, clock.instant());
    }

    public Clock getClock() {
        return clock;
    }

    public SlaConfig getSlaConfig() {
        return slaConfig;
    }

    public List<Patient> getPriorityQueueSnapshot() {
        return triageManager.getQueueSnapshot();
    }

    public Patient nextTriagePatient() {
        Patient patient = triageManager.pollNextPatient();
        if (patient == null) {
            return null;
        }
        patient.setAdmitted(false);
        return patient;
    }

    public Doctor assignAvailableDoctor() {
        Doctor doctor = doctorRepository.findAvailableDoctor();
        if (doctor == null) {
            throw new DoctorUnavailableException("No doctor is currently available.");
        }
        doctor.setAvailable(false);
        doctorRepository.update(doctor);
        return doctor;
    }

    public synchronized Admission admitPatient(String patientId, String doctorId, String bedId) throws InterruptedException {
        return databaseConnectionManager.inTransaction(() -> {
            Patient patient = patientRepository.findById(patientId);
            if (patient == null) {
                throw new ResourceNotFoundException("Patient not found: " + patientId);
            }
            if (patient.isAdmitted() || getActiveAdmissions().stream()
                    .anyMatch(admission -> admission.getPatientId().equals(patientId))) {
                throw new IllegalStateException("Patient is already admitted: " + patientId);
            }

            Doctor doctor = doctorRepository.findById(doctorId);
            if (doctor == null || !doctor.isOnDuty() || !doctor.isAvailable()
                    || getActiveAdmissions().stream().anyMatch(admission -> admission.getDoctorId().equals(doctorId))) {
                throw new DoctorUnavailableException("Doctor not available: " + doctorId);
            }

            Bed bed = bedManager.findBedById(bedId);
            if (bed == null || !bed.isAvailable()) {
                throw new BedUnavailableException("Bed not available: " + bedId);
            }
            if (getActiveAdmissions().stream().anyMatch(admission -> admission.getBedId().equals(bedId))) {
                throw new BedUnavailableException("Bed is already assigned to an active admission: " + bedId);
            }

            Bed assignedBed = bedManager.allocateBed(patient, bedId);
            assignedBed.setPatientId(patientId);
            bedRepository.update(assignedBed);

            String previousDoctorId = patient.getDoctorId();
            if (previousDoctorId != null && !previousDoctorId.isBlank()
                    && !previousDoctorId.equalsIgnoreCase(doctorId)) {
                Doctor previousDoctor = doctorRepository.findById(previousDoctorId);
                if (previousDoctor != null) {
                    previousDoctor.releasePatient(patientId);
                    previousDoctor.setAvailable(previousDoctor.isOnDuty()
                            && previousDoctor.getActivePatientCount() == 0);
                    doctorRepository.update(previousDoctor);
                }
            }

            doctor.assignPatient(patientId);
            doctor.setAvailable(false);
            doctorRepository.update(doctor);

            patient.setDoctorId(doctorId);
            patient.setAdmitted(true);
            patientRepository.update(patient);
            triageManager.removePatient(patientId);

            String admissionId = "ADM-" + nextNumericId(
                    admissionRepository.findAll().stream().map(Admission::getAdmissionId).toList(), "ADM-");
            Admission admission = new Admission(
                    admissionId, patientId, doctorId, bedId, patient.getEmergencyLevel(), LocalDateTime.now(clock));
            admissionRepository.save(admission);
            auditLogRepository.record("ADMISSION", patientId, patient.getName(), doctorId, bedId);
            return admission;
        });
    }

    public synchronized void dischargePatient(String patientId) throws InterruptedException {
        databaseConnectionManager.inTransaction(() -> {
            Patient patient = patientRepository.findById(patientId);
            if (patient == null) {
                throw new ResourceNotFoundException("Patient not found: " + patientId);
            }

            List<Admission> admissions = admissionRepository.findAll();
            Admission activeAdmission = admissions.stream()
                    .filter(admission -> admission.getPatientId().equals(patientId) && admission.isActive())
                    .findFirst()
                    .orElse(null);

            if (activeAdmission == null) {
                throw new ResourceNotFoundException("No active admission found for patient: " + patientId);
            }

            Doctor doctor = doctorRepository.findById(activeAdmission.getDoctorId());
            if (doctor != null) {
                doctor.releasePatient(patientId);
                boolean doctorHasOtherActiveAdmission = getActiveAdmissions().stream()
                        .anyMatch(admission -> !admission.getAdmissionId().equals(activeAdmission.getAdmissionId())
                                && admission.getDoctorId().equals(doctor.getDoctorId()));
                doctor.setAvailable(doctor.isOnDuty()
                        && !doctorHasOtherActiveAdmission
                        && doctor.getActivePatientCount() == 0);
                doctorRepository.update(doctor);
            }

            Bed bed = bedManager.findBedById(activeAdmission.getBedId());
            if (bed != null) {
                bedManager.releaseBed(activeAdmission.getBedId());
                bed.setStatus(BedStatus.AVAILABLE);
                bed.setPatientId(null);
                bedRepository.update(bed);
            }

            activeAdmission.setActive(false);
            activeAdmission.setDischargedAt(LocalDateTime.now(clock));
            admissionRepository.update(activeAdmission);

            patient.setAdmitted(false);
            patient.setDoctorId(null);
            patientRepository.update(patient);
            auditLogRepository.record(
                    "DISCHARGE", patientId, patient.getName(), activeAdmission.getDoctorId(), activeAdmission.getBedId());
            return null;
        });
    }

    public List<Admission> getActiveAdmissions() {
        return admissionRepository.findAll().stream()
                .filter(Admission::isActive)
                .toList();
    }

    public List<Admission> getAllAdmissions() {
        return admissionRepository.findAll();
    }

    /** True once the patient has any admission record, active or discharged. */
    public boolean hasAdmissionHistory(String patientId) {
        return getAllAdmissions().stream()
                .anyMatch(admission -> admission.getPatientId().equals(patientId));
    }

    public List<AuditLogEntry> getAuditLog() {
        return auditLogRepository.findAll();
    }

    public synchronized Doctor setDoctorOnDuty(String doctorId, boolean onDuty) {
        Doctor doctor = requireDoctor(doctorId);
        doctor.setOnDuty(onDuty);
        doctorRepository.update(doctor);
        return doctor;
    }

    public synchronized Doctor setDoctorMaxCapacity(String doctorId, int maxCapacity) {
        Doctor doctor = requireDoctor(doctorId);
        doctor.setMaxCapacity(maxCapacity);
        doctorRepository.update(doctor);
        return doctor;
    }

    public String inferRequiredSpecialization(Patient patient) {
        if (patient == null) {
            return "Emergency Medicine";
        }
        String symptoms = patient.getSymptoms() == null ? "" : patient.getSymptoms().toLowerCase(Locale.ROOT);
        if (symptoms.contains("chest")
                || symptoms.contains("cardiac")
                || symptoms.contains("heart")
                || symptoms.contains("nstemi")
                || symptoms.contains("angina")
                || symptoms.contains("coronary")
                || symptoms.contains("palpitation")
                || symptoms.contains("epigastric")) {
            return "Cardiology";
        }
        if (symptoms.contains("fracture")
                || symptoms.contains("trauma")
                || symptoms.contains("fall")
                || symptoms.contains("bleeding")
                || symptoms.contains("laceration")
                || symptoms.contains("deformity")
                || symptoms.contains("wound")
                || symptoms.contains("burn")) {
            return "Trauma Surgery";
        }
        return "Emergency Medicine";
    }

    public Optional<DoctorRecommendation> recommendDoctor(String patientId) {
        return recommendDoctor(patientId, null);
    }

    public Optional<DoctorRecommendation> recommendDoctor(String patientId, String requiredSpecialization) {
        Patient patient = requirePatient(patientId);
        String effectiveSpecialization = (requiredSpecialization == null || requiredSpecialization.isBlank())
                ? inferRequiredSpecialization(patient)
                : requiredSpecialization.trim();

        List<Doctor> eligible = getDoctors().stream()
                .filter(doctor -> specializationMatches(doctor.getSpecialization(), effectiveSpecialization))
                .filter(Doctor::isOnDuty)
                .filter(doctor -> doctor.getRemainingCapacity() > 0)
                .sorted(Comparator
                        .comparingInt(Doctor::getActivePatientCount)
                        .thenComparing(Comparator.comparingInt(Doctor::getRemainingCapacity).reversed())
                        .thenComparing(Doctor::getDoctorId, String.CASE_INSENSITIVE_ORDER))
                .toList();

        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        Doctor recommended = eligible.get(0);
        String rationale = String.format(Locale.ROOT,
                "Matches %s, on-duty, lowest active workload (%d/%d active, %d remaining)",
                recommended.getSpecialization(),
                recommended.getActivePatientCount(),
                recommended.getMaxCapacity(),
                recommended.getRemainingCapacity());
        return Optional.of(new DoctorRecommendation(
                recommended,
                effectiveSpecialization,
                recommended.getActivePatientCount(),
                recommended.getRemainingCapacity(),
                eligible,
                rationale
        ));
    }

    public synchronized Doctor allocateDoctor(String patientId, String doctorId) {
        Patient patient = requirePatient(patientId);
        boolean alreadyAdmitted = getActiveAdmissions().stream()
                .anyMatch(admission -> admission.getPatientId().equalsIgnoreCase(patient.getPatientId()));
        if (alreadyAdmitted || (patient.getDoctorId() != null && !patient.getDoctorId().isBlank())) {
            throw new IllegalStateException("Patient " + patient.getPatientId()
                    + " already has an active doctor allocation (" + patient.getDoctorId() + ").");
        }

        Doctor doctor = requireDoctor(doctorId);
        if (!doctor.isOnDuty()) {
            throw new DoctorUnavailableException("Doctor " + doctor.getDoctorId() + " is currently off-duty.");
        }
        if (doctor.getRemainingCapacity() <= 0) {
            throw new DoctorUnavailableException("Doctor " + doctor.getDoctorId()
                    + " has reached maximum capacity (" + doctor.getActivePatientCount()
                    + "/" + doctor.getMaxCapacity() + ").");
        }

        patient.setDoctorId(doctor.getDoctorId());
        patientRepository.update(patient);

        doctor.assignPatient(patient.getPatientId());
        doctorRepository.update(doctor);
        return doctor;
    }

    public synchronized Doctor reassignDoctor(String patientId, String newDoctorId) {
        Patient patient = requirePatient(patientId);
        boolean hasActiveAdmission = getActiveAdmissions().stream()
                .anyMatch(admission -> admission.getPatientId().equalsIgnoreCase(patient.getPatientId()));
        if (hasActiveAdmission) {
            throw new IllegalStateException("Patient " + patient.getPatientId()
                    + " has an active admission; discharge the patient before reassigning.");
        }
        String previousDoctorId = patient.getDoctorId();
        Doctor newDoctor = requireDoctor(newDoctorId);
        if (previousDoctorId != null && previousDoctorId.equalsIgnoreCase(newDoctor.getDoctorId())) {
            throw new IllegalArgumentException("Patient " + patient.getPatientId()
                    + " is already assigned to " + newDoctor.getDoctorId() + ".");
        }
        if (!newDoctor.isOnDuty()) {
            throw new DoctorUnavailableException("Doctor " + newDoctor.getDoctorId() + " is currently off-duty.");
        }
        if (newDoctor.getRemainingCapacity() <= 0) {
            throw new DoctorUnavailableException("Doctor " + newDoctor.getDoctorId()
                    + " has reached maximum capacity (" + newDoctor.getActivePatientCount()
                    + "/" + newDoctor.getMaxCapacity() + ").");
        }

        if (previousDoctorId != null && !previousDoctorId.isBlank()) {
            Doctor previousDoctor = requireDoctor(previousDoctorId);
            previousDoctor.releasePatient(patient.getPatientId());
            previousDoctor.setAvailable(previousDoctor.isOnDuty() && previousDoctor.getActivePatientCount() == 0);
            doctorRepository.update(previousDoctor);
        }

        patient.setDoctorId(newDoctor.getDoctorId());
        patientRepository.update(patient);

        newDoctor.assignPatient(patient.getPatientId());
        doctorRepository.update(newDoctor);
        return newDoctor;
    }

    public synchronized void releaseDoctorAllocation(String patientId) {
        Patient patient = requirePatient(patientId);
        boolean hasActiveAdmission = getActiveAdmissions().stream()
                .anyMatch(admission -> admission.getPatientId().equalsIgnoreCase(patient.getPatientId()));
        if (hasActiveAdmission) {
            throw new IllegalStateException("Patient " + patient.getPatientId()
                    + " has an active admission; discharge the patient to release both doctor and bed.");
        }
        String assignedDoctorId = patient.getDoctorId();
        if (assignedDoctorId == null || assignedDoctorId.isBlank()) {
            throw new ResourceNotFoundException("No active doctor allocation found for patient: " + patient.getPatientId());
        }

        patient.setDoctorId(null);
        patientRepository.update(patient);

        Doctor doctor = requireDoctor(assignedDoctorId);
        doctor.releasePatient(patient.getPatientId());
        doctor.setAvailable(doctor.isOnDuty() && doctor.getActivePatientCount() == 0);
        doctorRepository.update(doctor);
    }

    public List<Patient> getPatientsAssignedToDoctor(String doctorId) {
        requireDoctor(doctorId);
        return getPatients().stream()
                .filter(patient -> doctorId.equalsIgnoreCase(patient.getDoctorId()))
                .toList();
    }

    private Doctor requireDoctor(String doctorId) {
        if (doctorId == null || doctorId.isBlank()) {
            throw new IllegalArgumentException("Doctor ID is required.");
        }
        String trimmed = doctorId.trim();
        return getDoctors().stream()
                .filter(doctor -> doctor.getDoctorId().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Doctor not found: " + trimmed));
    }

    private boolean specializationMatches(String doctorSpecialization, String requiredSpecialization) {
        if (requiredSpecialization == null || requiredSpecialization.isBlank()
                || "ALL".equalsIgnoreCase(requiredSpecialization.trim())) {
            return true;
        }
        if (doctorSpecialization == null || doctorSpecialization.isBlank()) {
            return false;
        }
        String docSpec = doctorSpecialization.toLowerCase(Locale.ROOT);
        String reqSpec = requiredSpecialization.toLowerCase(Locale.ROOT);
        return docSpec.equals(reqSpec) || docSpec.contains(reqSpec) || reqSpec.contains(docSpec);
    }

    public record DoctorRecommendation(
            Doctor doctor,
            String requiredSpecialization,
            int activeWorkload,
            int remainingCapacity,
            List<Doctor> eligibleCandidates,
            String rationale
    ) {
    }

    public MedicalRecord addClinicalEncounter(String patientId, String doctorOrStaffId, String diagnosis,
                                              String notes, String treatment, String medications,
                                              String dischargeInstructions) {
        return addClinicalEncounter(patientId, doctorOrStaffId, diagnosis, notes, treatment, medications,
                dischargeInstructions, LocalDateTime.now());
    }

    public MedicalRecord addClinicalEncounter(String patientId, String doctorOrStaffId, String diagnosis,
                                              String notes, String treatment, String medications,
                                              String dischargeInstructions, LocalDateTime createdAt) {
        Patient patient = requirePatient(patientId);
        if (diagnosis == null || diagnosis.isBlank()) {
            throw new IllegalArgumentException("Diagnosis is required for a clinical encounter.");
        }
        if (notes == null || notes.isBlank()) {
            throw new IllegalArgumentException("Clinical observations and notes are required.");
        }

        String recordId = "ENC-" + nextNumericId(
                medicalRecordRepository.findAll().stream().map(MedicalRecord::getRecordId).toList(), "ENC-");
        MedicalRecord record = new MedicalRecord(
                recordId,
                patient.getPatientId(),
                normalizeOptional(doctorOrStaffId),
                diagnosis.trim(),
                notes.trim(),
                normalizeOptional(treatment),
                normalizeOptional(medications),
                normalizeOptional(dischargeInstructions),
                createdAt != null ? createdAt : LocalDateTime.now()
        );
        return medicalRecordRepository.save(record);
    }

    public List<MedicalRecord> getClinicalEncounters(String patientId) {
        requirePatient(patientId);
        return medicalRecordRepository.findByPatientId(patientId);
    }

    public VitalSignRecord recordVitals(String patientId, int heartRate, int systolicBp, int diastolicBp,
                                        double temperatureCelsius, int oxygenSaturation, int respiratoryRate) {
        return recordVitals(patientId, heartRate, systolicBp, diastolicBp, temperatureCelsius,
                oxygenSaturation, respiratoryRate, LocalDateTime.now());
    }

    public VitalSignRecord recordVitals(String patientId, int heartRate, int systolicBp, int diastolicBp,
                                        double temperatureCelsius, int oxygenSaturation, int respiratoryRate,
                                        LocalDateTime recordedAt) {
        Patient patient = requirePatient(patientId);
        validateVitals(heartRate, systolicBp, diastolicBp, temperatureCelsius, oxygenSaturation, respiratoryRate);

        String vitalId = "V-" + nextNumericId(
                vitalSignRepository.findAll().stream().map(VitalSignRecord::getVitalId).toList(), "V-");
        VitalSignRecord vital = new VitalSignRecord(
                vitalId,
                patient.getPatientId(),
                heartRate,
                systolicBp,
                diastolicBp,
                temperatureCelsius,
                oxygenSaturation,
                respiratoryRate,
                recordedAt != null ? recordedAt : LocalDateTime.now()
        );
        return vitalSignRepository.save(vital);
    }

    public List<VitalSignRecord> getVitalsHistory(String patientId) {
        requirePatient(patientId);
        return vitalSignRepository.findByPatientId(patientId);
    }

    public synchronized TriageRecord reassessTriage(String patientId, EmergencyLevel newSeverity,
                                                    String reason, String staffId) {
        return reassessTriage(patientId, newSeverity, reason, staffId, LocalDateTime.now());
    }

    public synchronized TriageRecord reassessTriage(String patientId, EmergencyLevel newSeverity,
                                                    String reason, String staffId, LocalDateTime triagedAt) {
        if (newSeverity == null) {
            throw new IllegalArgumentException("New triage severity is required.");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Reason for triage reassessment is required.");
        }

        try {
            return databaseConnectionManager.inTransaction(() -> {
                Patient patient = requirePatient(patientId);
                EmergencyLevel previousSeverity = patient.getEmergencyLevel();
                if (newSeverity == previousSeverity) {
                    throw new IllegalArgumentException(
                            "New severity must differ from current severity (" + previousSeverity + ").");
                }

                patient.setEmergencyLevel(newSeverity);
                patientRepository.update(patient);
                triageManager.updatePatientPriority(patient);

                String triageId = nextTriageId();
                TriageRecord record = new TriageRecord(
                        triageId,
                        patient.getPatientId(),
                        previousSeverity,
                        newSeverity,
                        reason.trim(),
                        normalizeOptional(staffId),
                        triagedAt != null ? triagedAt : LocalDateTime.now()
                );
                return triageRecordRepository.save(record);
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Triage reassessment was interrupted.", e);
        }
    }

    public List<TriageRecord> getTriageHistory(String patientId) {
        requirePatient(patientId);
        return triageRecordRepository.findByPatientId(patientId);
    }

    public EmergencyLevel getInitialTriageSeverity(Patient patient) {
        if (patient == null) {
            return null;
        }
        List<TriageRecord> history = triageRecordRepository.findByPatientId(patient.getPatientId());
        if (history.isEmpty()) {
            return patient.getEmergencyLevel();
        }
        TriageRecord earliest = history.get(0);
        return earliest.getPreviousSeverity() != null
                ? earliest.getPreviousSeverity()
                : earliest.getEmergencyLevel();
    }

    private Patient requirePatient(String patientId) {
        if (patientId == null || patientId.isBlank()) {
            throw new IllegalArgumentException("Patient ID is required.");
        }
        String trimmed = patientId.trim();
        Patient exact = patientRepository.findById(trimmed);
        if (exact != null) {
            return exact;
        }
        return patientRepository.findAll().stream()
                .filter(p -> p.getPatientId().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Patient not found: " + trimmed));
    }

    private void validateVitals(int heartRate, int systolicBp, int diastolicBp,
                                double temperatureCelsius, int oxygenSaturation, int respiratoryRate) {
        if (heartRate < 20 || heartRate > 300) {
            throw new IllegalArgumentException("Heart rate must be between 20 and 300 bpm.");
        }
        if (systolicBp < 40 || systolicBp > 300) {
            throw new IllegalArgumentException("Systolic blood pressure must be between 40 and 300 mmHg.");
        }
        if (diastolicBp < 20 || diastolicBp > 200) {
            throw new IllegalArgumentException("Diastolic blood pressure must be between 20 and 200 mmHg.");
        }
        if (diastolicBp >= systolicBp) {
            throw new IllegalArgumentException("Diastolic blood pressure must be lower than systolic blood pressure.");
        }
        if (Double.isNaN(temperatureCelsius) || Double.isInfinite(temperatureCelsius)
                || temperatureCelsius < 25.0 || temperatureCelsius > 45.0) {
            throw new IllegalArgumentException("Body temperature must be between 25.0 and 45.0 C.");
        }
        if (oxygenSaturation < 30 || oxygenSaturation > 100) {
            throw new IllegalArgumentException("Oxygen saturation (SpO2) must be between 30 and 100%.");
        }
        if (respiratoryRate < 4 || respiratoryRate > 70) {
            throw new IllegalArgumentException("Respiratory rate must be between 4 and 70 breaths/min.");
        }
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String nextTriageId() {
        List<String> ids = triageRecordRepository.findAll().stream()
                .map(TriageRecord::getTriageRecordId)
                .filter(id -> id != null && !id.isBlank())
                .toList();
        return "TR-" + nextNumericId(ids, "TR-");
    }

    public HospitalAnalytics.Overview getAnalytics() {
        return HospitalAnalytics.generateOverview(
                getPatients(),
                admissionRepository.findAll(),
                getBeds(),
                slaConfig,
                clock.instant()
        );
    }

    public void exportAnalytics(Path outputPath) throws IOException {
        HospitalAnalytics.exportCsv(outputPath, getAnalytics());
    }

    public void close() {
        databaseConnectionManager.close();
    }

    public boolean isDatabaseConnected() {
        return databaseConnectionManager.isConnected();
    }

    private int nextNumericId(List<String> existingIds, String prefix) {
        return existingIds.stream()
                .filter(id -> id.startsWith(prefix))
                .map(id -> id.substring(prefix.length()))
                .mapToInt(suffix -> {
                    try {
                        return Integer.parseInt(suffix);
                    } catch (NumberFormatException ignored) {
                        return 0;
                    }
                })
                .max()
                .orElse(0) + 1;
    }
}
