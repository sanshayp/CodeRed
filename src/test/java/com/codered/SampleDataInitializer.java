package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Patient;
import com.codered.service.HospitalService;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Isolated test-only fixture helper.
 * Populates a purely in-memory HospitalService for automated tests without touching production startup or MySQL.
 */
final class SampleDataInitializer {
    private static final Set<HospitalService> INITIALIZED_SERVICES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final Set<String> SAMPLE_PATIENT_NAMES = Set.of(
            "Elena Vance",
            "Marcus Holloway",
            "Priya Nair",
            "David Morales",
            "Hannah Brooks"
    );

    private SampleDataInitializer() {
    }

    static HospitalService createIsolatedSampleService() {
        return createIsolatedSampleService(Clock.systemDefaultZone());
    }

    static HospitalService createIsolatedSampleService(Clock clock) {
        HospitalService sampleService = new HospitalService(new InMemoryOnlyConnectionManager(), clock);
        load(sampleService);
        return sampleService;
    }

    static boolean load(HospitalService service) {
        Objects.requireNonNull(service, "HospitalService is required.");
        if (service.isDatabaseConnected()) {
            throw new IllegalStateException(
                    "SampleDataInitializer cannot load sample records into a connected database session.");
        }
        synchronized (INITIALIZED_SERVICES) {
            boolean alreadyPresent = INITIALIZED_SERVICES.contains(service)
                    || service.getPatients().stream()
                    .anyMatch(patient -> SAMPLE_PATIENT_NAMES.contains(patient.getName()));
            if (alreadyPresent) {
                INITIALIZED_SERVICES.add(service);
                return false;
            }

            LocalDateTime now = LocalDateTime.now(service.getClock());

            if (service.getDoctors().stream().noneMatch(d -> "D-104".equals(d.getDoctorId()))) {
                service.addDoctor("D-104", "Dr. Rohan Verma", "Emergency Medicine", 3);
            }
            if (service.getDoctors().stream().noneMatch(d -> "D-105".equals(d.getDoctorId()))) {
                service.addDoctor("D-105", "Dr. Clara Jensen", "Cardiology", 2);
                service.setDoctorOnDuty("D-105", false);
            }

            // Patient 1: Initial NORMAL (120m SLA -> NORMAL at 40m), reassessed to URGENT (30m SLA -> BREACHED)
            Patient elena = service.registerPatient(
                    "Elena Vance", 34, Gender.FEMALE, "555-0101",
                    "Persistent cough, low-grade fever, mild fatigue",
                    EmergencyLevel.NORMAL, now.minusMinutes(40));
            service.recordVitals(
                    elena.getPatientId(), 86, 118, 76, 37.9, 97, 18, now.minusMinutes(35));
            service.addClinicalEncounter(
                    elena.getPatientId(), "D-101",
                    "Viral upper respiratory infection",
                    "Mild pharyngeal erythema; lungs clear to auscultation bilaterally.",
                    "Oral hydration and antipyretic therapy",
                    "Acetaminophen 500 mg PO every 6 hours PRN",
                    null,
                    now.minusMinutes(25));
            service.recordVitals(
                    elena.getPatientId(), 104, 128, 82, 38.8, 92, 24, now.minusMinutes(10));
            service.reassessTriage(
                    elena.getPatientId(), EmergencyLevel.URGENT,
                    "SpO2 dropped from 97% to 92% with new tachypnea and rising fever",
                    "D-101", now.minusMinutes(8));
            service.recordVitals(
                    elena.getPatientId(), 96, 122, 78, 38.1, 96, 20, now.minusMinutes(4));
            service.addClinicalEncounter(
                    elena.getPatientId(), "D-101",
                    "Acute bronchitis with transient hypoxia",
                    "Responded well to bronchodilator nebulization; SpO2 stabilized at 96% on room air.",
                    "Albuterol nebulizer treatment (2.5 mg) and chest physiotherapy",
                    "Albuterol inhaler 2 puffs q4-6h PRN; Azithromycin 500 mg day 1",
                    "Return immediately if shortness of breath worsens, SpO2 drops below 94%, or fever exceeds 39.5 C.",
                    now.minusMinutes(2));

            // Patient 2: Multiple triage reassessments (NORMAL -> URGENT -> CRITICAL, 12m wait vs 5m SLA -> BREACHED)
            Patient marcus = service.registerPatient(
                    "Marcus Holloway", 58, Gender.MALE, "555-0102",
                    "Intermittent epigastric discomfort after meals",
                    EmergencyLevel.NORMAL, now.minusMinutes(12));
            service.recordVitals(
                    marcus.getPatientId(), 78, 124, 80, 36.8, 99, 16, now.minusMinutes(11));
            service.recordVitals(
                    marcus.getPatientId(), 108, 146, 92, 37.1, 95, 22, now.minusMinutes(8));
            service.reassessTriage(
                    marcus.getPatientId(), EmergencyLevel.URGENT,
                    "Discomfort migrated to substernal chest with diaphoresis and tachycardia",
                    "D-103", now.minusMinutes(7));
            service.addClinicalEncounter(
                    marcus.getPatientId(), "D-103",
                    "Suspected acute coronary syndrome - rule out NSTEMI",
                    "12-lead ECG shows mild ST depression in V4-V6; serial troponin drawn.",
                    "Continuous cardiac monitoring and supplemental O2 at 2 L/min",
                    "Aspirin 325 mg chewed; Nitroglycerin 0.4 mg SL",
                    null,
                    now.minusMinutes(6));
            service.recordVitals(
                    marcus.getPatientId(), 126, 88, 58, 36.6, 91, 28, now.minusMinutes(3));
            service.reassessTriage(
                    marcus.getPatientId(), EmergencyLevel.CRITICAL,
                    "Acute hypotension (88/58 mmHg) and persistent chest pain requiring immediate resuscitation",
                    "D-103", now.minusMinutes(2));
            service.addClinicalEncounter(
                    marcus.getPatientId(), "D-103",
                    "Non-ST elevation myocardial infarction (NSTEMI) with hemodynamic instability",
                    "Troponin I elevated; cardiology cath lab team alerted for urgent intervention.",
                    "IV fluid bolus 250 mL normal saline, dual antiplatelet therapy, heparin infusion",
                    "Clopidogrel 300 mg loading dose; Heparin IV bolus and continuous drip",
                    null,
                    now.minusMinutes(1));

            // Patient 3: Initial CRITICAL severity at 4m wait (80% of 5m SLA -> APPROACHING)
            Patient priya = service.registerPatient(
                    "Priya Nair", 27, Gender.FEMALE, "555-0103",
                    "Severe anaphylactic reaction with facial swelling and stridor",
                    EmergencyLevel.CRITICAL, now.minusMinutes(4));
            service.recordVitals(
                    priya.getPatientId(), 132, 84, 52, 36.9, 89, 30, now.minusMinutes(3));
            service.addClinicalEncounter(
                    priya.getPatientId(), "D-102",
                    "Severe anaphylaxis secondary to accidental peanut exposure",
                    "Inspiratory stridor and generalized urticaria on arrival; airway stabilized post-epinephrine.",
                    "IM Epinephrine 0.3 mg, high-flow oxygen, IV crystalloid resuscitation",
                    "Epinephrine 0.3 mg IM; Diphenhydramine 50 mg IV; Methylprednisolone 125 mg IV",
                    null,
                    now.minusMinutes(2));
            service.recordVitals(
                    priya.getPatientId(), 96, 116, 74, 36.8, 98, 18, now.minusMinutes(1));

            // Patient 4: Initial URGENT severity at 18m wait (60% of 30m SLA -> NORMAL)
            Patient david = service.registerPatient(
                    "David Morales", 41, Gender.MALE, "555-0104",
                    "Right ankle deformity and severe pain after fall",
                    EmergencyLevel.URGENT, now.minusMinutes(18));
            service.recordVitals(
                    david.getPatientId(), 98, 138, 86, 36.7, 99, 18, now.minusMinutes(15));
            service.addClinicalEncounter(
                    david.getPatientId(), "D-102",
                    "Closed right lateral malleolus fracture",
                    "Distal neurovascular status intact; X-ray confirms non-displaced distal fibula fracture.",
                    "Posterior short-leg fiberglass splint applied with ice and elevation",
                    "Ibuprofen 600 mg PO q8h PRN; Acetaminophen 500 mg PO q6h PRN",
                    "Non-weight-bearing on right leg with crutches; follow up with orthopedics in 5 days.",
                    now.minusMinutes(10));
            service.recordVitals(
                    david.getPatientId(), 80, 124, 78, 36.7, 99, 16, now.minusMinutes(5));

            // Patient 5: Initial NORMAL severity at 20m wait (16.7% of 120m SLA -> NORMAL)
            Patient hannah = service.registerPatient(
                    "Hannah Brooks", 23, Gender.FEMALE, "555-0105",
                    "Minor superficial laceration on left forearm, bleeding controlled",
                    EmergencyLevel.NORMAL, now.minusMinutes(20));
            service.recordVitals(
                    hannah.getPatientId(), 74, 116, 72, 36.6, 99, 15, now.minusMinutes(15));

            INITIALIZED_SERVICES.add(service);
            return true;
        }
    }

    private static final class InMemoryOnlyConnectionManager extends DatabaseConnectionManager {
        @Override
        public synchronized Connection getConnection() {
            return null;
        }

        @Override
        public synchronized boolean isConnected() {
            return false;
        }
    }
}
