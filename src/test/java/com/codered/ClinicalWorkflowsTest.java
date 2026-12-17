package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.exception.ResourceNotFoundException;
import com.codered.model.MedicalRecord;
import com.codered.model.Patient;
import com.codered.model.TriageRecord;
import com.codered.model.VitalSignRecord;
import com.codered.service.HospitalService;
import com.codered.util.DatabaseConnectionManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClinicalWorkflowsTest {

    @Test
    void multipleClinicalEncountersArePreservedPerPatient() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient patient = service.registerPatient(
                "Maya Patel", 38, Gender.FEMALE, "555-0191", "Chest tightness", EmergencyLevel.URGENT);

        LocalDateTime t1 = LocalDateTime.of(2026, 12, 17, 9, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 17, 10, 30);

        MedicalRecord first = service.addClinicalEncounter(
                patient.getPatientId(), "D-101", "Suspected angina", "ECG ordered",
                "IV nitroglycerin", "Aspirin 325mg", null, t1);
        MedicalRecord second = service.addClinicalEncounter(
                patient.getPatientId(), "D-103", "Stable angina", "Troponin negative; pain resolved",
                "Observation completed", "Atorvastatin 40mg daily", "Follow up with cardiology in 48 hours", t2);

        List<MedicalRecord> records = service.getClinicalEncounters(patient.getPatientId());
        assertEquals(2, records.size());
        assertEquals(first.getRecordId(), records.get(0).getRecordId());
        assertEquals(second.getRecordId(), records.get(1).getRecordId());
        assertEquals("Suspected angina", records.get(0).getDiagnosis());
        assertEquals("Stable angina", records.get(1).getDiagnosis());
        assertEquals("Follow up with cardiology in 48 hours", records.get(1).getDischargeInstructions());
    }

    @Test
    void vitalsArePreservedAndReturnedInChronologicalOrder() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient patient = service.registerPatient(
                "Liam Chen", 45, Gender.MALE, "555-0144", "Fever and cough", EmergencyLevel.NORMAL);

        LocalDateTime later = LocalDateTime.of(2026, 12, 17, 11, 0);
        LocalDateTime earlier = LocalDateTime.of(2026, 12, 17, 8, 15);
        LocalDateTime middle = LocalDateTime.of(2026, 12, 17, 9, 45);

        service.recordVitals(patient.getPatientId(), 108, 134, 84, 38.6, 94, 22, later);
        service.recordVitals(patient.getPatientId(), 92, 120, 78, 37.9, 97, 18, earlier);
        service.recordVitals(patient.getPatientId(), 100, 128, 80, 38.2, 95, 20, middle);

        List<VitalSignRecord> history = service.getVitalsHistory(patient.getPatientId());
        assertEquals(3, history.size());
        assertEquals(earlier, history.get(0).getRecordedAt());
        assertEquals(middle, history.get(1).getRecordedAt());
        assertEquals(later, history.get(2).getRecordedAt());
        assertEquals(92, history.get(0).getHeartRate());
        assertEquals(108, history.get(2).getHeartRate());
    }

    @Test
    void triageReassessmentPreservesHistoryAndUpdatesPriorityQueue() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient urgentPatient = service.registerPatient(
                "Urgent First", 50, Gender.MALE, "", "Fracture", EmergencyLevel.URGENT);
        Patient normalPatient = service.registerPatient(
                "Deteriorating Patient", 61, Gender.FEMALE, "", "Shortness of breath", EmergencyLevel.NORMAL);

        assertEquals(urgentPatient.getPatientId(), service.getTriageQueue().get(0).getPatientId());
        assertEquals(urgentPatient.getPatientId(), service.getPriorityQueueSnapshot().get(0).getPatientId());

        TriageRecord reassessment = service.reassessTriage(
                normalPatient.getPatientId(),
                EmergencyLevel.CRITICAL,
                "Patient's condition has worsened with SpO2 drop",
                "D-101");

        assertNotNull(reassessment.getTriageRecordId());
        assertEquals(EmergencyLevel.NORMAL, reassessment.getPreviousSeverity());
        assertEquals(EmergencyLevel.CRITICAL, reassessment.getNewSeverity());
        assertEquals("D-101", reassessment.getStaffId());

        Patient updated = service.getPatients().stream()
                .filter(p -> p.getPatientId().equals(normalPatient.getPatientId()))
                .findFirst()
                .orElseThrow();
        assertEquals(EmergencyLevel.CRITICAL, updated.getEmergencyLevel());
        assertEquals(EmergencyLevel.NORMAL, service.getInitialTriageSeverity(updated));

        List<TriageRecord> triageHistory = service.getTriageHistory(normalPatient.getPatientId());
        assertEquals(2, triageHistory.size());
        assertNull(triageHistory.get(0).getPreviousSeverity());
        assertEquals(EmergencyLevel.NORMAL, triageHistory.get(0).getNewSeverity());
        assertEquals(EmergencyLevel.NORMAL, triageHistory.get(1).getPreviousSeverity());
        assertEquals(EmergencyLevel.CRITICAL, triageHistory.get(1).getNewSeverity());

        assertEquals(normalPatient.getPatientId(), service.getTriageQueue().get(0).getPatientId());
        assertEquals(normalPatient.getPatientId(), service.getPriorityQueueSnapshot().get(0).getPatientId());
        assertEquals(normalPatient.getPatientId(), service.nextTriagePatient().getPatientId());
    }

    @Test
    void invalidClinicalEncounterVitalsAndReassessmentInputsAreRejected() {
        HospitalService service = new HospitalService(inMemoryConnectionManager());
        Patient patient = service.registerPatient(
                "Noah Kim", 29, Gender.MALE, "", "Dizziness", EmergencyLevel.NORMAL);

        assertThrows(ResourceNotFoundException.class, () -> service.addClinicalEncounter(
                "P-999", "D-101", "Dx", "Notes", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> service.addClinicalEncounter(
                patient.getPatientId(), "D-101", "   ", "Notes", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> service.addClinicalEncounter(
                patient.getPatientId(), "D-101", "Vertigo", "", null, null, null));

        assertThrows(IllegalArgumentException.class, () -> service.recordVitals(
                patient.getPatientId(), 0, 120, 80, 37.0, 98, 16));
        assertThrows(IllegalArgumentException.class, () -> service.recordVitals(
                patient.getPatientId(), 78, 110, 115, 37.0, 98, 16));
        assertThrows(IllegalArgumentException.class, () -> service.recordVitals(
                patient.getPatientId(), 78, 120, 80, 50.0, 98, 16));
        assertThrows(IllegalArgumentException.class, () -> service.recordVitals(
                patient.getPatientId(), 78, 120, 80, 37.0, 105, 16));
        assertThrows(IllegalArgumentException.class, () -> service.recordVitals(
                patient.getPatientId(), 78, 120, 80, 37.0, 98, 0));

        assertThrows(IllegalArgumentException.class, () -> service.reassessTriage(
                patient.getPatientId(), null, "Reason", "D-101"));
        assertThrows(IllegalArgumentException.class, () -> service.reassessTriage(
                patient.getPatientId(), EmergencyLevel.URGENT, "   ", "D-101"));
        assertThrows(IllegalArgumentException.class, () -> service.reassessTriage(
                patient.getPatientId(), EmergencyLevel.NORMAL, "Same level", "D-101"));
        assertThrows(ResourceNotFoundException.class, () -> service.reassessTriage(
                "P-UNKNOWN", EmergencyLevel.CRITICAL, "Reason", null));
    }

    @Test
    void jdbcSchemaInitializationAndPreparedStatementsExecuteWhenConnectedAndFailureThrowsGracefully() {
        List<String> executedSql = new ArrayList<>();
        DatabaseConnectionManager jdbcStub = recordingJdbcManager(executedSql, false);
        HospitalService service = new HospitalService(jdbcStub);

        assertTrue(executedSql.stream().anyMatch(sql -> sql.contains("CREATE TABLE IF NOT EXISTS patient_vitals")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.contains("CREATE TABLE IF NOT EXISTS medical_records")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.contains("CREATE TABLE IF NOT EXISTS triage_records")));

        Patient registered = service.registerPatient("JDBC Test", 33, Gender.OTHER, "", "Pain", EmergencyLevel.NORMAL);
        service.addClinicalEncounter(registered.getPatientId(), "D-101", "Migraine", "Rested", "Analgesic", "Ibuprofen", "Hydrate");
        service.recordVitals(registered.getPatientId(), 80, 120, 80, 37.0, 99, 16);
        service.reassessTriage(registered.getPatientId(), EmergencyLevel.URGENT, "Pain escalated", "D-101");

        assertTrue(executedSql.stream().anyMatch(sql -> sql.startsWith("INSERT INTO patients")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.startsWith("INSERT INTO triage_records")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.startsWith("INSERT INTO medical_records")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.startsWith("INSERT INTO patient_vitals")));
        assertTrue(executedSql.stream().anyMatch(sql -> sql.startsWith("UPDATE patients")));

        DatabaseConnectionManager failingSqlManager = recordingJdbcManager(new ArrayList<>(), true);
        assertThrows(IllegalStateException.class, () -> new HospitalService(failingSqlManager));

        HospitalService fallbackService = new HospitalService(inMemoryConnectionManager());
        Patient fallbackPatient = fallbackService.registerPatient(
                "Fallback Patient", 40, Gender.FEMALE, "", "Fever", EmergencyLevel.URGENT);
        fallbackService.recordVitals(fallbackPatient.getPatientId(), 88, 124, 78, 38.1, 97, 18);
        assertEquals(1, fallbackService.getVitalsHistory(fallbackPatient.getPatientId()).size());
    }

    private DatabaseConnectionManager inMemoryConnectionManager() {
        return new DatabaseConnectionManager() {
            @Override
            public Connection getConnection() {
                return null;
            }
        };
    }

    private DatabaseConnectionManager recordingJdbcManager(List<String> executedSql, boolean failOnSql) {
        ResultSet emptyResultSet = (ResultSet) Proxy.newProxyInstance(
                ResultSet.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "next" -> false;
                    case "close" -> null;
                    default -> defaultReturnValue(method.getReturnType());
                });

        ResultSet patientRowResultSet = createSinglePatientResultSet("P-1");

        DatabaseMetaData metadata = (DatabaseMetaData) Proxy.newProxyInstance(
                DatabaseMetaData.class.getClassLoader(),
                new Class<?>[]{DatabaseMetaData.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getColumns" -> emptyResultSet;
                    default -> defaultReturnValue(method.getReturnType());
                });

        Statement statement = (Statement) Proxy.newProxyInstance(
                Statement.class.getClassLoader(),
                new Class<?>[]{Statement.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "executeUpdate" -> {
                        if (failOnSql) {
                            throw new SQLException("Simulated SQL failure");
                        }
                        executedSql.add((String) args[0]);
                        yield 0;
                    }
                    case "close" -> null;
                    default -> defaultReturnValue(method.getReturnType());
                });

        Connection connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "createStatement" -> statement;
                    case "getMetaData" -> metadata;
                    case "getCatalog" -> "mydb";
                    case "getAutoCommit" -> true;
                    case "isClosed" -> false;
                    case "prepareStatement" -> {
                        String sql = (String) args[0];
                        executedSql.add(sql);
                        yield Proxy.newProxyInstance(
                                PreparedStatement.class.getClassLoader(),
                                new Class<?>[]{PreparedStatement.class},
                                (psProxy, psMethod, psArgs) -> switch (psMethod.getName()) {
                                    case "executeQuery" -> {
                                        if (failOnSql) {
                                            throw new SQLException("Simulated query failure");
                                        }
                                        if (sql.contains("FROM patients WHERE patient_id")) {
                                            yield createSinglePatientResultSet("P-1");
                                        }
                                        yield emptyResultSet;
                                    }
                                    case "executeUpdate" -> {
                                        if (failOnSql) {
                                            throw new SQLException("Simulated update failure");
                                        }
                                        yield 1;
                                    }
                                    case "close" -> null;
                                    default -> defaultReturnValue(psMethod.getReturnType());
                                });
                    }
                    case "close", "setAutoCommit", "commit", "rollback" -> null;
                    default -> defaultReturnValue(method.getReturnType());
                });

        return new DatabaseConnectionManager() {
            @Override
            public Connection getConnection() {
                return connection;
            }

            @Override
            public synchronized <T> T inTransaction(TransactionWork<T> work) throws InterruptedException {
                return work.execute();
            }
        };
    }

    private ResultSet createSinglePatientResultSet(String patientId) {
        final boolean[] consumed = {false};
        return (ResultSet) Proxy.newProxyInstance(
                ResultSet.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "next" -> {
                        if (!consumed[0]) {
                            consumed[0] = true;
                            yield true;
                        }
                        yield false;
                    }
                    case "getString" -> switch ((String) args[0]) {
                        case "patient_id" -> patientId;
                        case "name" -> "JDBC Test";
                        case "gender" -> "OTHER";
                        case "contact" -> "";
                        case "symptoms" -> "Pain";
                        case "emergency_level" -> "NORMAL";
                        case "doctor_id" -> null;
                        default -> null;
                    };
                    case "getInt" -> 33;
                    case "getLong" -> System.currentTimeMillis();
                    case "getBoolean" -> false;
                    case "close" -> null;
                    default -> defaultReturnValue(method.getReturnType());
                });
    }

    private Object defaultReturnValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class || type == long.class) {
            return 0;
        }
        if (type == double.class || type == float.class) {
            return 0.0;
        }
        return null;
    }
}
