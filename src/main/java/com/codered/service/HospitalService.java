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
import com.codered.model.Patient;
import com.codered.repository.AdmissionRepository;
import com.codered.repository.AuditLogRepository;
import com.codered.repository.BedRepository;
import com.codered.repository.DatabaseInitializer;
import com.codered.repository.DoctorRepository;
import com.codered.repository.PatientRepository;
import com.codered.util.DatabaseConnectionManager;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class HospitalService {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final BedRepository bedRepository;
    private final AdmissionRepository admissionRepository;
    private final AuditLogRepository auditLogRepository;
    private final TriageManager triageManager = new TriageManager();
    private final BedManager bedManager = new BedManager();

    public HospitalService() {
        this(new DatabaseConnectionManager());
    }

    public HospitalService(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
        this.patientRepository = new PatientRepository(databaseConnectionManager);
        this.doctorRepository = new DoctorRepository(databaseConnectionManager);
        this.bedRepository = new BedRepository(databaseConnectionManager);
        this.admissionRepository = new AdmissionRepository(databaseConnectionManager);
        this.auditLogRepository = new AuditLogRepository(databaseConnectionManager);
        new DatabaseInitializer(databaseConnectionManager).initialize();
        seedInitialData();
        for (Bed bed : bedRepository.findAll()) {
            if (bedManager.findBedById(bed.getBedId()) == null) {
                bedManager.addBed(bed);
            }
        }
        for (Patient patient : patientRepository.findAll()) {
            if (!patient.isAdmitted() && !hasAdmissionHistory(patient.getPatientId())) {
                triageManager.enqueuePatient(patient);
            }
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
        String patientId = "P-" + nextNumericId(
                patientRepository.findAll().stream().map(Patient::getPatientId).toList(), "P-");
        Patient patient = new Patient(patientId, name, age, gender, contact, symptoms, emergencyLevel);
        patientRepository.save(patient);
        triageManager.enqueuePatient(patient);
        return patient;
    }

    public Doctor addDoctor(String doctorId, String name, String specialization) {
        Doctor doctor = new Doctor(doctorId, name, specialization);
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
        List<String> assignedDoctorIds = getActiveAdmissions().stream()
                .map(Admission::getDoctorId)
                .toList();
        List<Doctor> doctors = doctorRepository.findAll();
        doctors.stream()
                .filter(doctor -> assignedDoctorIds.contains(doctor.getDoctorId()))
                .forEach(doctor -> doctor.setAvailable(false));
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
        // The snapshot already comes back in TRIAGE_ORDER, the filters keep that order.
        return triageManager.getQueueSnapshot().stream()
                .filter(patient -> !patient.isAdmitted())
                .filter(patient -> !hasAdmissionHistory(patient.getPatientId()))
                .toList();
    }

    public boolean hasAdmissionHistory(String patientId) {
        return admissionRepository.findAll().stream()
                .anyMatch(admission -> admission.getPatientId().equals(patientId));
    }

    /**
     * Every admission recorded for one patient, oldest first, whether it is still
     * active or already discharged.
     */
    public List<Admission> getAdmissionsFor(String patientId) {
        return admissionRepository.findAll().stream()
                .filter(admission -> admission.getPatientId().equals(patientId))
                .sorted(Comparator.comparing(Admission::getAdmittedAt)
                        .thenComparing(Admission::getAdmissionId))
                .toList();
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
            if (doctor == null || !doctor.isAvailable()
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

            doctor.setAvailable(false);
            doctorRepository.update(doctor);

            patient.setDoctorId(doctorId);
            patient.setAdmitted(true);
            patientRepository.update(patient);
            triageManager.removePatient(patient);

            String admissionId = "ADM-" + nextNumericId(
                    admissionRepository.findAll().stream().map(Admission::getAdmissionId).toList(), "ADM-");
            Admission admission = new Admission(admissionId, patientId, doctorId, bedId, patient.getEmergencyLevel());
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
                boolean doctorHasOtherActiveAdmission = getActiveAdmissions().stream()
                        .anyMatch(admission -> !admission.getAdmissionId().equals(activeAdmission.getAdmissionId())
                                && admission.getDoctorId().equals(doctor.getDoctorId()));
                doctor.setAvailable(!doctorHasOtherActiveAdmission);
                doctorRepository.update(doctor);
            }

            Bed bed = bedManager.findBedById(activeAdmission.getBedId());
            if (bed != null) {
                bedManager.releaseBed(activeAdmission.getBedId());
                bedRepository.update(bed);
            }

            activeAdmission.setActive(false);
            activeAdmission.setDischargedAt(LocalDateTime.now());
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

    public List<AuditLogEntry> getAuditLog() {
        return auditLogRepository.findAll();
    }

    public HospitalAnalytics.Overview getAnalytics() {
        return HospitalAnalytics.generateOverview(
                getPatients(),
                admissionRepository.findAll(),
                getBeds()
        );
    }

    public void exportAnalytics(Path outputPath) throws IOException {
        HospitalAnalytics.exportCsv(outputPath, getAnalytics());
    }

    public void close() {
        databaseConnectionManager.close();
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
