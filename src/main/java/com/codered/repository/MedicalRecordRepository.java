package com.codered.repository;

import com.codered.model.MedicalRecord;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Persistence repository for patient clinical encounter records with in-memory fallback.
 */
public class MedicalRecordRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<MedicalRecord> inMemoryRecords = new ArrayList<>();

    public MedicalRecordRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public MedicalRecord save(MedicalRecord record) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryRecords.add(record);
                return record;
            }

            String sql = "INSERT INTO medical_records "
                    + "(record_id, patient_id, doctor_id, diagnosis, notes, treatment, medications, discharge_instructions, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, record.getRecordId());
                statement.setString(2, record.getPatientId());
                statement.setString(3, record.getDoctorId());
                statement.setString(4, record.getDiagnosis());
                statement.setString(5, record.getNotes());
                statement.setString(6, record.getTreatment());
                statement.setString(7, record.getMedications());
                statement.setString(8, record.getDischargeInstructions());
                statement.setTimestamp(9, Timestamp.valueOf(record.getCreatedAt()));
                statement.executeUpdate();
            }
            return record;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save clinical encounter record " + record.getRecordId() + ".", e);
        }
    }

    public List<MedicalRecord> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryRecords.stream()
                        .sorted(Comparator.comparing(MedicalRecord::getCreatedAt))
                        .toList();
            }

            String sql = "SELECT record_id, patient_id, doctor_id, diagnosis, notes, treatment, medications, "
                    + "discharge_instructions, created_at FROM medical_records "
                    + "ORDER BY created_at ASC, LENGTH(record_id) ASC, record_id ASC";
            List<MedicalRecord> records = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
            }
            return records;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load clinical encounter records from MySQL.", e);
        }
    }

    public List<MedicalRecord> findByPatientId(String patientId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryRecords.stream()
                        .filter(record -> record.getPatientId().equalsIgnoreCase(patientId))
                        .sorted(Comparator.comparing(MedicalRecord::getCreatedAt))
                        .toList();
            }

            String sql = "SELECT record_id, patient_id, doctor_id, diagnosis, notes, treatment, medications, "
                    + "discharge_instructions, created_at FROM medical_records "
                    + "WHERE LOWER(patient_id) = LOWER(?) "
                    + "ORDER BY created_at ASC, LENGTH(record_id) ASC, record_id ASC";
            List<MedicalRecord> records = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, patientId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        records.add(mapRow(resultSet));
                    }
                }
            }
            return records;
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Unable to load clinical encounter records for patient " + patientId + " from MySQL.", e);
        }
    }

    private MedicalRecord mapRow(ResultSet resultSet) throws SQLException {
        Timestamp createdAt = resultSet.getTimestamp("created_at");
        return new MedicalRecord(
                resultSet.getString("record_id"),
                resultSet.getString("patient_id"),
                resultSet.getString("doctor_id"),
                resultSet.getString("diagnosis"),
                resultSet.getString("notes"),
                resultSet.getString("treatment"),
                resultSet.getString("medications"),
                resultSet.getString("discharge_instructions"),
                createdAt != null ? createdAt.toLocalDateTime() : null
        );
    }
}
