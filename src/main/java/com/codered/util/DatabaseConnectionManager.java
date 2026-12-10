package com.codered.util;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DatabaseConnectionManager implements AutoCloseable {
    private Connection physicalConnection;
    private Connection sharedConnection;
    private boolean connectionAttempted;
    private boolean connectionStatusReported;

    public synchronized Connection getConnection() {
        if (connectionAttempted) {
            return sharedConnection;
        }

        connectionAttempted = true;
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            physicalConnection = DriverManager.getConnection(
                    DatabaseConfig.getUrl(),
                    DatabaseConfig.getUsername(),
                    DatabaseConfig.getPassword()
            );
            sharedConnection = createSharedHandle(physicalConnection);
            reportConnectionStatus("CONNECTED to MySQL database '"
                    + physicalConnection.getCatalog() + "' as user '" + DatabaseConfig.getUsername() + "'.");
            return sharedConnection;
        } catch (ClassNotFoundException | SQLException | RuntimeException e) {
            reportConnectionStatus("WARNING: MySQL connection failed. The application is using its "
                    + "in-memory fallback; no data will persist. " + e.getMessage());
            return null;
        }
    }

    public synchronized boolean isConnected() {
        return physicalConnection != null;
    }

    public synchronized <T> T inTransaction(TransactionWork<T> work) throws InterruptedException {
        Connection connection = getConnection();
        if (connection == null) {
            return work.execute();
        }

        try {
            physicalConnection.setAutoCommit(false);
            T result = work.execute();
            physicalConnection.commit();
            return result;
        } catch (InterruptedException | RuntimeException e) {
            rollback(e);
            throw e;
        } catch (SQLException e) {
            rollback(e);
            throw new IllegalStateException("Database transaction failed.", e);
        } finally {
            try {
                if (!physicalConnection.isClosed() && !physicalConnection.getAutoCommit()) {
                    physicalConnection.setAutoCommit(true);
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Unable to restore database auto-commit mode.", e);
            }
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (physicalConnection != null) {
                physicalConnection.close();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Unable to close the MySQL connection.", e);
        } finally {
            physicalConnection = null;
            sharedConnection = null;
            // connectionAttempted used to stay true after a close, so every later
            // getConnection() answered null and the repositories silently fell back to
            // their in-memory lists -- writes looked successful and went nowhere.
            // Reset both flags so the next call connects again and reports the result.
            connectionAttempted = false;
            connectionStatusReported = false;
        }
    }

    private Connection createSharedHandle(Connection delegate) {
        InvocationHandler handler = (proxy, method, args) -> invokeConnectionMethod(proxy, delegate, method, args);
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, handler);
    }

    private Object invokeConnectionMethod(Object proxy, Connection delegate, Method method, Object[] args)
            throws Throwable {
        if ("close".equals(method.getName())) {
            return null;
        }
        if ("isClosed".equals(method.getName())) {
            return delegate.isClosed();
        }
        if ("toString".equals(method.getName())) {
            return "Shared JDBC connection [" + delegate + "]";
        }
        if ("hashCode".equals(method.getName())) {
            return System.identityHashCode(proxy);
        }
        if ("equals".equals(method.getName())) {
            return proxy == args[0];
        }
        try {
            return method.invoke(delegate, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private void rollback(Exception cause) {
        try {
            physicalConnection.rollback();
        } catch (SQLException rollbackFailure) {
            cause.addSuppressed(rollbackFailure);
        }
    }

    private void reportConnectionStatus(String message) {
        if (!connectionStatusReported) {
            connectionStatusReported = true;
            System.out.println("DATABASE: " + message);
        }
    }

    @FunctionalInterface
    public interface TransactionWork<T> {
        T execute() throws InterruptedException;
    }
}
