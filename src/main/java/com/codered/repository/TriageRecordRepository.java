package com.codered.repository;

import com.codered.enums.EmergencyLevel;
import com.codered.model.TriageRecord;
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
 * Persistence repository for initial triage and reassessment history with in-memory fallback.
 */
public class TriageRecordRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<TriageRecord> inMemoryRecords = new ArrayList<>();

    public TriageRecordRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public TriageRecord save(TriageRecord record) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryRecords.add(record);
                return record;
            }

            String sql = "INSERT INTO triage_records "
                    + "(triage_id, patient_id, previous_severity, emergency_level, reason, staff_id, triaged_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, record.getTriageRecordId());
                statement.setString(2, record.getPatientId());
                statement.setString(3, record.getPreviousSeverity() == null ? null : record.getPreviousSeverity().name());
                statement.setString(4, record.getEmergencyLevel().name());
                statement.setString(5, record.getReason());
                statement.setString(6, record.getStaffId());
                statement.setTimestamp(7, Timestamp.valueOf(record.getTriagedAt()));
                statement.executeUpdate();
            }
            return record;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save triage record " + record.getTriageRecordId() + ".", e);
        }
    }

    public List<TriageRecord> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryRecords.stream()
                        .sorted(Comparator.comparing(TriageRecord::getTriagedAt))
                        .toList();
            }

            String sql = "SELECT record_id, triage_id, patient_id, previous_severity, emergency_level, reason, "
                    + "staff_id, triaged_at FROM triage_records ORDER BY triaged_at ASC, record_id ASC";
            List<TriageRecord> records = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
            }
            return records;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load triage records from MySQL.", e);
        }
    }

    public List<TriageRecord> findByPatientId(String patientId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryRecords.stream()
                        .filter(record -> record.getPatientId().equalsIgnoreCase(patientId))
                        .sorted(Comparator.comparing(TriageRecord::getTriagedAt))
                        .toList();
            }

            String sql = "SELECT record_id, triage_id, patient_id, previous_severity, emergency_level, reason, "
                    + "staff_id, triaged_at FROM triage_records "
                    + "WHERE LOWER(patient_id) = LOWER(?) "
                    + "ORDER BY triaged_at ASC, record_id ASC";
            List<TriageRecord> records = new ArrayList<>();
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
                    "Unable to load triage records for patient " + patientId + " from MySQL.", e);
        }
    }

    private TriageRecord mapRow(ResultSet resultSet) throws SQLException {
        String triageId = resultSet.getString("triage_id");
        if (triageId == null || triageId.isBlank()) {
            triageId = "TR-" + resultSet.getInt("record_id");
        }
        String previousRaw = resultSet.getString("previous_severity");
        EmergencyLevel previous = previousRaw == null || previousRaw.isBlank()
                ? null
                : EmergencyLevel.valueOf(previousRaw);
        Timestamp triagedAt = resultSet.getTimestamp("triaged_at");
        return new TriageRecord(
                triageId,
                resultSet.getString("patient_id"),
                previous,
                EmergencyLevel.valueOf(resultSet.getString("emergency_level")),
                resultSet.getString("reason"),
                resultSet.getString("staff_id"),
                triagedAt != null ? triagedAt.toLocalDateTime() : null
        );
    }
}
