package com.codered.repository;

import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

public class DatabaseInitializer {
    private final DatabaseConnectionManager databaseConnectionManager;

    public DatabaseInitializer(DatabaseConnectionManager databaseConnectionManager) {
        this.databaseConnectionManager = databaseConnectionManager;
    }

    public void initialize() {
        try (Connection connection = databaseConnectionManager.getConnection();
             Statement statement = connection != null ? connection.createStatement() : null) {
            if (statement == null) {
                return;
            }

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS patients (
                        patient_id VARCHAR(50) PRIMARY KEY,
                        name VARCHAR(100) NOT NULL,
                        age INT NOT NULL,
                        gender VARCHAR(20) NOT NULL,
                        contact VARCHAR(100),
                        symptoms TEXT,
                        emergency_level VARCHAR(30) NOT NULL,
                        arrival_time BIGINT NOT NULL,
                        admitted BOOLEAN DEFAULT FALSE,
                        doctor_id VARCHAR(50)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS doctors (
                        doctor_id VARCHAR(50) PRIMARY KEY,
                        name VARCHAR(100) NOT NULL,
                        specialization VARCHAR(100) NOT NULL,
                        available BOOLEAN DEFAULT TRUE
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS beds (
                        bed_id VARCHAR(50) PRIMARY KEY,
                        department_name VARCHAR(100) NOT NULL,
                        status VARCHAR(30) NOT NULL,
                        patient_id VARCHAR(50)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admissions (
                        admission_id VARCHAR(50) PRIMARY KEY,
                        patient_id VARCHAR(50) NOT NULL,
                        doctor_id VARCHAR(50) NOT NULL,
                        bed_id VARCHAR(50) NOT NULL,
                        emergency_level VARCHAR(30) NOT NULL,
                        admitted_at TIMESTAMP NOT NULL,
                        discharged_at TIMESTAMP NULL,
                        active BOOLEAN DEFAULT TRUE
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS medical_records (
                        record_id VARCHAR(50) PRIMARY KEY,
                        patient_id VARCHAR(50) NOT NULL,
                        doctor_id VARCHAR(50),
                        diagnosis TEXT,
                        notes TEXT,
                        treatment TEXT,
                        medications TEXT,
                        discharge_instructions TEXT,
                        created_at TIMESTAMP NOT NULL,
                        FOREIGN KEY (patient_id) REFERENCES patients(patient_id)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS triage_records (
                        record_id INT AUTO_INCREMENT PRIMARY KEY,
                        triage_id VARCHAR(50),
                        patient_id VARCHAR(50) NOT NULL,
                        previous_severity VARCHAR(30),
                        emergency_level VARCHAR(30) NOT NULL,
                        reason TEXT,
                        staff_id VARCHAR(50),
                        triaged_at TIMESTAMP NOT NULL,
                        FOREIGN KEY (patient_id) REFERENCES patients(patient_id)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS patient_vitals (
                        vital_id VARCHAR(50) PRIMARY KEY,
                        patient_id VARCHAR(50) NOT NULL,
                        heart_rate INT NOT NULL,
                        systolic_bp INT NOT NULL,
                        diastolic_bp INT NOT NULL,
                        temperature_celsius DOUBLE NOT NULL,
                        oxygen_saturation INT NOT NULL,
                        respiratory_rate INT NOT NULL,
                        recorded_at TIMESTAMP NOT NULL,
                        FOREIGN KEY (patient_id) REFERENCES patients(patient_id)
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS departments (
                        department_id VARCHAR(50) PRIMARY KEY,
                        name VARCHAR(100) NOT NULL
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS codered_audit_log (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY,
                        action VARCHAR(30) NOT NULL,
                        patient_id VARCHAR(50) NOT NULL,
                        patient_name VARCHAR(100) NOT NULL,
                        doctor_id VARCHAR(50),
                        bed_id VARCHAR(50),
                        occurred_at TIMESTAMP NOT NULL
                    )
                    """);

            migrateExistingClinicalTables(connection, statement);
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to initialize CodeRed database schema.", e);
        }
    }

    private void migrateExistingClinicalTables(Connection connection, Statement statement) throws SQLException {
        Map<String, Boolean> medicalColumns = getColumnNullability(connection, "medical_records");
        if (Boolean.FALSE.equals(medicalColumns.get("doctor_id"))) {
            statement.executeUpdate("ALTER TABLE medical_records MODIFY COLUMN doctor_id VARCHAR(50) NULL");
        }
        addColumnIfMissing(statement, medicalColumns, "medical_records", "treatment", "TEXT");
        addColumnIfMissing(statement, medicalColumns, "medical_records", "medications", "TEXT");
        addColumnIfMissing(statement, medicalColumns, "medical_records", "discharge_instructions", "TEXT");

        Map<String, Boolean> triageColumns = getColumnNullability(connection, "triage_records");
        addColumnIfMissing(statement, triageColumns, "triage_records", "triage_id", "VARCHAR(50)");
        addColumnIfMissing(statement, triageColumns, "triage_records", "previous_severity", "VARCHAR(30)");
        addColumnIfMissing(statement, triageColumns, "triage_records", "reason", "TEXT");
        addColumnIfMissing(statement, triageColumns, "triage_records", "staff_id", "VARCHAR(50)");
    }

    private void addColumnIfMissing(Statement statement, Map<String, Boolean> existingColumns,
                                    String tableName, String columnName, String definition) throws SQLException {
        if (!existingColumns.containsKey(columnName)) {
            statement.executeUpdate("ALTER TABLE " + tableName + " ADD COLUMN " + columnName + " " + definition);
        }
    }

    private Map<String, Boolean> getColumnNullability(Connection connection, String tableName) throws SQLException {
        Map<String, Boolean> columns = new HashMap<>();
        DatabaseMetaData metadata = connection.getMetaData();
        try (ResultSet resultSet = metadata.getColumns(connection.getCatalog(), null, tableName, null)) {
            while (resultSet.next()) {
                String name = resultSet.getString("COLUMN_NAME").toLowerCase();
                boolean nullable = !"NO".equalsIgnoreCase(resultSet.getString("IS_NULLABLE"));
                columns.put(name, nullable);
            }
        }
        return columns;
    }
}
