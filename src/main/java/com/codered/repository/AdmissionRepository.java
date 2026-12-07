package com.codered.repository;

import com.codered.enums.EmergencyLevel;
import com.codered.model.Admission;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class AdmissionRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<Admission> inMemoryAdmissions = new ArrayList<>();

    public AdmissionRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public Admission save(Admission admission) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryAdmissions.add(admission);
                return admission;
            }

            String sql = "INSERT INTO admissions (admission_id, patient_id, doctor_id, bed_id, emergency_level, admitted_at, discharged_at, active) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, admission.getAdmissionId());
                statement.setString(2, admission.getPatientId());
                statement.setString(3, admission.getDoctorId());
                statement.setString(4, admission.getBedId());
                statement.setString(5, admission.getEmergencyLevel().name());
                statement.setTimestamp(6, Timestamp.valueOf(admission.getAdmittedAt()));
                statement.setTimestamp(7, admission.getDischargedAt() == null ? null : Timestamp.valueOf(admission.getDischargedAt()));
                statement.setBoolean(8, admission.isActive());
                statement.executeUpdate();
            }
            return admission;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save admission " + admission.getAdmissionId() + ".", e);
        }
    }

    public List<Admission> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryAdmissions.stream()
                        .sorted(Comparator.comparing(Admission::getAdmittedAt)
                                .thenComparing(Admission::getAdmissionId))
                        .toList();
            }

            String sql = "SELECT * FROM admissions ORDER BY admitted_at, admission_id";
            List<Admission> admissions = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    admissions.add(mapRow(resultSet));
                }
            }
            return admissions;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load admissions from MySQL.", e);
        }
    }

    public void update(Admission admission) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryAdmissions.removeIf(existing -> existing.getAdmissionId().equals(admission.getAdmissionId()));
                inMemoryAdmissions.add(admission);
                return;
            }

            String sql = "UPDATE admissions SET patient_id = ?, doctor_id = ?, bed_id = ?, emergency_level = ?, admitted_at = ?, discharged_at = ?, active = ? WHERE admission_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, admission.getPatientId());
                statement.setString(2, admission.getDoctorId());
                statement.setString(3, admission.getBedId());
                statement.setString(4, admission.getEmergencyLevel().name());
                statement.setTimestamp(5, Timestamp.valueOf(admission.getAdmittedAt()));
                statement.setTimestamp(6, admission.getDischargedAt() == null ? null : Timestamp.valueOf(admission.getDischargedAt()));
                statement.setBoolean(7, admission.isActive());
                statement.setString(8, admission.getAdmissionId());
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update admission " + admission.getAdmissionId() + ".", e);
        }
    }

    private Admission mapRow(ResultSet resultSet) throws SQLException {
        Admission admission = new Admission(
                resultSet.getString("admission_id"),
                resultSet.getString("patient_id"),
                resultSet.getString("doctor_id"),
                resultSet.getString("bed_id"),
                EmergencyLevel.valueOf(resultSet.getString("emergency_level"))
        );
        admission.setActive(resultSet.getBoolean("active"));
        Timestamp dischargedAt = resultSet.getTimestamp("discharged_at");
        if (dischargedAt != null) {
            admission.setDischargedAt(dischargedAt.toLocalDateTime());
        }
        return admission;
    }
}
