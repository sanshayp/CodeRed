package com.codered.repository;

import com.codered.enums.BedStatus;
import com.codered.model.Bed;
import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class BedRepository {
    private final DatabaseConnectionManager databaseConnectionManager;
    private final List<Bed> inMemoryBeds = new ArrayList<>();

    public BedRepository(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public Bed save(Bed bed) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryBeds.add(bed);
                return bed;
            }

            String sql = "INSERT INTO beds (bed_id, department_name, status, patient_id) VALUES (?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, bed.getBedId());
                statement.setString(2, bed.getDepartmentName());
                statement.setString(3, bed.getStatus().name());
                statement.setString(4, bed.getPatientId());
                statement.executeUpdate();
            }
            return bed;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to save bed " + bed.getBedId() + ".", e);
        }
    }

    public List<Bed> findAll() {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return new ArrayList<>(inMemoryBeds);
            }

            String sql = "SELECT * FROM beds";
            List<Bed> beds = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    beds.add(mapRow(resultSet));
                }
            }
            return beds;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load beds from MySQL.", e);
        }
    }

    public Bed findById(String bedId) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                return inMemoryBeds.stream()
                        .filter(bed -> bed.getBedId().equals(bedId))
                        .findFirst()
                        .orElse(null);
            }

            String sql = "SELECT * FROM beds WHERE bed_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, bedId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return mapRow(resultSet);
                    }
                }
            }
            return null;
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to load bed " + bedId + " from MySQL.", e);
        }
    }

    public void update(Bed bed) {
        try (Connection connection = databaseConnectionManager.getConnection()) {
            if (connection == null) {
                inMemoryBeds.removeIf(existing -> existing.getBedId().equals(bed.getBedId()));
                inMemoryBeds.add(bed);
                return;
            }

            String sql = "UPDATE beds SET department_name = ?, status = ?, patient_id = ? WHERE bed_id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, bed.getDepartmentName());
                statement.setString(2, bed.getStatus().name());
                statement.setString(3, bed.getPatientId());
                statement.setString(4, bed.getBedId());
                statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to update bed " + bed.getBedId() + ".", e);
        }
    }

    private Bed mapRow(ResultSet resultSet) throws SQLException {
        Bed bed = new Bed(resultSet.getString("bed_id"), resultSet.getString("department_name"));
        bed.setStatus(BedStatus.valueOf(resultSet.getString("status")));
        bed.setPatientId(resultSet.getString("patient_id"));
        return bed;
    }
}
