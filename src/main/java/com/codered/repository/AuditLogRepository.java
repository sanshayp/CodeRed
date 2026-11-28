package com.codered.repository;

import com.codered.model.AuditLogEntry;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public class AuditLogRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<AuditLogEntry> inMemoryEntries = new ArrayList<>();
    private final AtomicLong sequence = new AtomicLong(1);

    public AuditLogRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public void record(String action, String patientId, String patientName, String doctorId, String bedId) {
        LocalDateTime occurredAt = LocalDateTime.now();
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryEntries.add(new AuditLogEntry(
                        sequence.getAndIncrement(), action, patientId, patientName, doctorId, bedId, occurredAt));
                return;
            }

            String sql = "INSERT INTO codered_audit_log "
                    + "(action, patient_id, patient_name, doctor_id, bed_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, action);
                statement.setString(2, patientId);
                statement.setString(3, patientName);
                statement.setString(4, doctorId);
                statement.setString(5, bedId);
                statement.setTimestamp(6, Timestamp.valueOf(occurredAt));
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to record the admission/discharge audit event.", e);
        }
    }

    public List<AuditLogEntry> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryEntries.stream()
                        .sorted(Comparator.comparing(AuditLogEntry::occurredAt).reversed())
                        .toList();
            }

            List<AuditLogEntry> entries = new ArrayList<>();
            String sql = "SELECT id, action, patient_id, patient_name, doctor_id, bed_id, occurred_at "
                    + "FROM codered_audit_log ORDER BY occurred_at DESC, id DESC";
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    Timestamp occurredAt = resultSet.getTimestamp("occurred_at");
                    entries.add(new AuditLogEntry(
                            resultSet.getLong("id"),
                            resultSet.getString("action"),
                            resultSet.getString("patient_id"),
                            resultSet.getString("patient_name"),
                            resultSet.getString("doctor_id"),
                            resultSet.getString("bed_id"),
                            occurredAt.toLocalDateTime()
                    ));
                }
            }
            return entries;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load the admission/discharge audit log.", e);
        }
    }
}
