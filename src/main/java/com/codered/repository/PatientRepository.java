package com.codered.repository;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Patient;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class PatientRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<Patient> inMemoryPatients = new ArrayList<>();

    public PatientRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public Patient save(Patient patient) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryPatients.add(patient);
                return patient;
            }

            String sql = "INSERT INTO patients (patient_id, name, age, gender, contact, symptoms, emergency_level, arrival_time, admitted, doctor_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, patient.getPatientId());
                statement.setString(2, patient.getName());
                statement.setInt(3, patient.getAge());
                statement.setString(4, patient.getGender().name());
                statement.setString(5, patient.getContact());
                statement.setString(6, patient.getSymptoms());
                statement.setString(7, patient.getEmergencyLevel().name());
                statement.setLong(8, patient.getArrivalTimeMillis());
                statement.setBoolean(9, patient.isAdmitted());
                statement.setString(10, patient.getDoctorId());
                statement.executeUpdate();
            }
            return patient;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save patient " + patient.getPatientId() + ".", e);
        }
    }

    public List<Patient> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return new ArrayList<>(inMemoryPatients);
            }

            String sql = "SELECT * FROM patients";
            List<Patient> patients = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    patients.add(mapRow(resultSet));
                }
            }
            return patients;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load patients from MySQL.", e);
        }
    }

    public Patient findById(String patientId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryPatients.stream()
                        .filter(patient -> patient.getPatientId().equals(patientId))
                        .findFirst()
                        .orElse(null);
            }

            String sql = "SELECT * FROM patients WHERE patient_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, patientId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return mapRow(resultSet);
                    }
                }
            }
            return null;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load patient " + patientId + " from MySQL.", e);
        }
    }

    public void update(Patient patient) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryPatients.removeIf(existing -> existing.getPatientId().equals(patient.getPatientId()));
                inMemoryPatients.add(patient);
                return;
            }

            String sql = "UPDATE patients SET name = ?, age = ?, gender = ?, contact = ?, symptoms = ?, emergency_level = ?, arrival_time = ?, admitted = ?, doctor_id = ? WHERE patient_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, patient.getName());
                statement.setInt(2, patient.getAge());
                statement.setString(3, patient.getGender().name());
                statement.setString(4, patient.getContact());
                statement.setString(5, patient.getSymptoms());
                statement.setString(6, patient.getEmergencyLevel().name());
                statement.setLong(7, patient.getArrivalTimeMillis());
                statement.setBoolean(8, patient.isAdmitted());
                statement.setString(9, patient.getDoctorId());
                statement.setString(10, patient.getPatientId());
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update patient " + patient.getPatientId() + ".", e);
        }
    }

    public long countByPriority(EmergencyLevel emergencyLevel) {
        return findAll().stream()
                .filter(patient -> patient.getEmergencyLevel() == emergencyLevel)
                .count();
    }

    private Patient mapRow(ResultSet resultSet) throws SQLException {
        Patient patient = new Patient(
                resultSet.getString("patient_id"),
                resultSet.getString("name"),
                resultSet.getInt("age"),
                Gender.valueOf(resultSet.getString("gender")),
                resultSet.getString("contact"),
                resultSet.getString("symptoms"),
                EmergencyLevel.valueOf(resultSet.getString("emergency_level"))
        );
        patient.setArrivalTimeMillis(resultSet.getLong("arrival_time"));
        patient.setAdmitted(resultSet.getBoolean("admitted"));
        patient.setDoctorId(resultSet.getString("doctor_id"));
        return patient;
    }
}
