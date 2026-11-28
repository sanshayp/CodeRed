package com.codered.repository;

import com.codered.model.Doctor;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class DoctorRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<Doctor> inMemoryDoctors = new ArrayList<>();

    public DoctorRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public Doctor save(Doctor doctor) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryDoctors.add(doctor);
                return doctor;
            }

            String sql = "INSERT INTO doctors (doctor_id, name, specialization, available) VALUES (?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, doctor.getDoctorId());
                statement.setString(2, doctor.getName());
                statement.setString(3, doctor.getSpecialization());
                statement.setBoolean(4, doctor.isAvailable());
                statement.executeUpdate();
            }
            return doctor;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save doctor " + doctor.getDoctorId() + ".", e);
        }
    }

    public List<Doctor> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return new ArrayList<>(inMemoryDoctors);
            }

            String sql = "SELECT * FROM doctors";
            List<Doctor> doctors = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    doctors.add(mapRow(resultSet));
                }
            }
            return doctors;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load doctors from MySQL.", e);
        }
    }

    public Doctor findById(String doctorId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryDoctors.stream()
                        .filter(doctor -> doctor.getDoctorId().equals(doctorId))
                        .findFirst()
                        .orElse(null);
            }

            String sql = "SELECT * FROM doctors WHERE doctor_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, doctorId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return mapRow(resultSet);
                    }
                }
            }
            return null;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load doctor " + doctorId + " from MySQL.", e);
        }
    }

    public Doctor findAvailableDoctor() {
        return findAll().stream()
                .filter(Doctor::isAvailable)
                .findFirst()
                .orElse(null);
    }

    public void update(Doctor doctor) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryDoctors.removeIf(existing -> existing.getDoctorId().equals(doctor.getDoctorId()));
                inMemoryDoctors.add(doctor);
                return;
            }

            String sql = "UPDATE doctors SET name = ?, specialization = ?, available = ? WHERE doctor_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, doctor.getName());
                statement.setString(2, doctor.getSpecialization());
                statement.setBoolean(3, doctor.isAvailable());
                statement.setString(4, doctor.getDoctorId());
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update doctor " + doctor.getDoctorId() + ".", e);
        }
    }

    private Doctor mapRow(ResultSet resultSet) throws SQLException {
        Doctor doctor = new Doctor(
                resultSet.getString("doctor_id"),
                resultSet.getString("name"),
                resultSet.getString("specialization")
        );
        doctor.setAvailable(resultSet.getBoolean("available"));
        return doctor;
    }
}
