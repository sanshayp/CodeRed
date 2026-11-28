package com.codered.app;

import com.codered.util.DatabaseConnectionManager;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class DatabaseConnectionTest {
    private DatabaseConnectionTest() {
    }

    public static void main(String[] args) throws SQLException {
        boolean dumpRows = args.length == 0 || "--dump".equals(args[0]);
        if (args.length > 1 || (args.length == 1 && !dumpRows && !"--check".equals(args[0]))) {
            throw new IllegalArgumentException("Usage: DatabaseConnectionTest [--check|--dump]");
        }

        try (DatabaseConnectionManager manager = new DatabaseConnectionManager()) {
            Connection managedConnection = manager.getConnection();
            if (managedConnection == null) {
                throw new SQLException("Unable to connect to the configured MySQL database.");
            }
            try (Connection connection = managedConnection) {
                System.out.printf("Verified database '%s' on %s.%n",
                        connection.getCatalog(),
                        connection.getMetaData().getDatabaseProductName());
                try (Statement statement = connection.createStatement();
                     ResultSet resultSet = statement.executeQuery("SELECT DATABASE(), CURRENT_USER()")) {
                    resultSet.next();
                    System.out.printf("Session: database=%s, account=%s%n",
                            resultSet.getString(1), resultSet.getString(2));
                }
                verifyUpdatePermissions(connection);
                for (String table : getTables(connection)) {
                    if (dumpRows) {
                        dumpTable(connection, table);
                    } else {
                        printTableCount(connection, table);
                    }
                }
            }
        }
    }

    private static void verifyUpdatePermissions(Connection connection) throws SQLException {
        boolean originalAutoCommit = connection.getAutoCommit();
        try {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("UPDATE patients SET admitted = admitted WHERE 1 = 0");
                statement.executeUpdate("UPDATE doctors SET available = available WHERE 1 = 0");
                statement.executeUpdate("UPDATE beds SET status = status WHERE 1 = 0");
                statement.executeUpdate("UPDATE admissions SET active = active WHERE 1 = 0");
            }
            connection.rollback();
            System.out.println("Verified UPDATE privileges on patients, doctors, beds, and admissions (no rows changed).");
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    private static List<String> getTables(Connection connection) throws SQLException {
        List<String> tables = new ArrayList<>();
        DatabaseMetaData metadata = connection.getMetaData();
        try (ResultSet resultSet = metadata.getTables(connection.getCatalog(), null, "%", new String[]{"TABLE"})) {
            while (resultSet.next()) {
                tables.add(resultSet.getString("TABLE_NAME"));
            }
        }
        return tables;
    }

    private static void printTableCount(Connection connection, String table) throws SQLException {
        String sql = "SELECT COUNT(*) FROM " + quoteIdentifier(table);
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            System.out.printf("%s: %d row(s)%n", table, resultSet.getLong(1));
        }
    }

    private static void dumpTable(Connection connection, String table) throws SQLException {
        String sql = "SELECT * FROM " + quoteIdentifier(table);
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            int columnCount = resultSet.getMetaData().getColumnCount();
            System.out.printf("%n%s%n", table);
            while (resultSet.next()) {
                for (int column = 1; column <= columnCount; column++) {
                    if (column > 1) {
                        System.out.print(" | ");
                    }
                    System.out.printf("%s=%s",
                            resultSet.getMetaData().getColumnLabel(column),
                            resultSet.getString(column));
                }
                System.out.println();
            }
        }
    }

    private static String quoteIdentifier(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }
}
