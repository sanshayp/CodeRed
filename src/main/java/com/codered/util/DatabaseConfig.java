package com.codered.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class DatabaseConfig {
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/codered_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final Properties PROPERTIES = load();

    private DatabaseConfig() {
    }

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream inputStream = DatabaseConfig.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (inputStream != null) {
                properties.load(inputStream);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read database configuration.", e);
        }

        Path localConfig = Path.of("config", "db.properties");
        if (Files.isRegularFile(localConfig)) {
            try (InputStream inputStream = Files.newInputStream(localConfig)) {
                properties.load(inputStream);
            } catch (IOException e) {
                throw new IllegalStateException("Unable to read local database configuration.", e);
            }
        }
        return properties;
    }

    public static String getUrl() {
        return System.getenv().getOrDefault("DB_URL", PROPERTIES.getProperty("db.url", DEFAULT_URL));
    }

    public static String getUsername() {
        return System.getenv().getOrDefault("DB_USERNAME", PROPERTIES.getProperty("db.username", "root"));
    }

    public static String getPassword() {
        return System.getenv().getOrDefault("DB_PASSWORD", PROPERTIES.getProperty("db.password", ""));
    }
}
