package com.codered.repository;

import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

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
                        doctor_id VARCHAR(50) NOT NULL,
                        diagnosis TEXT,
                        notes TEXT,
                        created_at TIMESTAMP NOT NULL
                    )
                    """);

            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS triage_records (
                        record_id INT AUTO_INCREMENT PRIMARY KEY,
                        patient_id VARCHAR(50) NOT NULL,
                        emergency_level VARCHAR(30) NOT NULL,
                        triaged_at TIMESTAMP NOT NULL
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
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to initialize CodeRed database schema.", e);
        }
    }
}
