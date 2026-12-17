package com.codered.repository;

import com.codered.model.VitalSignRecord;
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
 * Persistence repository for historical patient vital-sign measurements with in-memory fallback.
 */
public class VitalSignRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<VitalSignRecord> inMemoryVitals = new ArrayList<>();

    public VitalSignRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public VitalSignRecord save(VitalSignRecord vital) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryVitals.add(vital);
                return vital;
            }

            String sql = "INSERT INTO patient_vitals "
                    + "(vital_id, patient_id, heart_rate, systolic_bp, diastolic_bp, temperature_celsius, "
                    + "oxygen_saturation, respiratory_rate, recorded_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, vital.getVitalId());
                statement.setString(2, vital.getPatientId());
                statement.setInt(3, vital.getHeartRate());
                statement.setInt(4, vital.getSystolicBp());
                statement.setInt(5, vital.getDiastolicBp());
                statement.setDouble(6, vital.getTemperatureCelsius());
                statement.setInt(7, vital.getOxygenSaturation());
                statement.setInt(8, vital.getRespiratoryRate());
                statement.setTimestamp(9, Timestamp.valueOf(vital.getRecordedAt()));
                statement.executeUpdate();
            }
            return vital;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save vitals measurement " + vital.getVitalId() + ".", e);
        }
    }

    public List<VitalSignRecord> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryVitals.stream()
                        .sorted(Comparator.comparing(VitalSignRecord::getRecordedAt))
                        .toList();
            }

            String sql = "SELECT vital_id, patient_id, heart_rate, systolic_bp, diastolic_bp, temperature_celsius, "
                    + "oxygen_saturation, respiratory_rate, recorded_at FROM patient_vitals "
                    + "ORDER BY recorded_at ASC, LENGTH(vital_id) ASC, vital_id ASC";
            List<VitalSignRecord> vitals = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    vitals.add(mapRow(resultSet));
                }
            }
            return vitals;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load vitals measurements from MySQL.", e);
        }
    }

    public List<VitalSignRecord> findByPatientId(String patientId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryVitals.stream()
                        .filter(vital -> vital.getPatientId().equalsIgnoreCase(patientId))
                        .sorted(Comparator.comparing(VitalSignRecord::getRecordedAt))
                        .toList();
            }

            String sql = "SELECT vital_id, patient_id, heart_rate, systolic_bp, diastolic_bp, temperature_celsius, "
                    + "oxygen_saturation, respiratory_rate, recorded_at FROM patient_vitals "
                    + "WHERE LOWER(patient_id) = LOWER(?) "
                    + "ORDER BY recorded_at ASC, LENGTH(vital_id) ASC, vital_id ASC";
            List<VitalSignRecord> vitals = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, patientId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        vitals.add(mapRow(resultSet));
                    }
                }
            }
            return vitals;
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Unable to load vitals measurements for patient " + patientId + " from MySQL.", e);
        }
    }

    private VitalSignRecord mapRow(ResultSet resultSet) throws SQLException {
        Timestamp recordedAt = resultSet.getTimestamp("recorded_at");
        return new VitalSignRecord(
                resultSet.getString("vital_id"),
                resultSet.getString("patient_id"),
                resultSet.getInt("heart_rate"),
                resultSet.getInt("systolic_bp"),
                resultSet.getInt("diastolic_bp"),
                resultSet.getDouble("temperature_celsius"),
                resultSet.getInt("oxygen_saturation"),
                resultSet.getInt("respiratory_rate"),
                recordedAt != null ? recordedAt.toLocalDateTime() : null
        );
    }
}
