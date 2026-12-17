package com.codered.util;

import com.codered.enums.EmergencyLevel;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Central configuration for severity-based waiting-time SLA thresholds and approaching alert ratio.
 * Default values (CRITICAL=5m, URGENT=30m, NORMAL=120m, approaching=80%) are demonstration settings
 * for operational monitoring and are not official clinical standards.
 */
public final class SlaConfig {
    public static final long DEFAULT_CRITICAL_MINUTES = 5L;
    public static final long DEFAULT_URGENT_MINUTES = 30L;
    public static final long DEFAULT_NORMAL_MINUTES = 120L;
    public static final double DEFAULT_APPROACHING_RATIO = 0.80;

    private static final SlaConfig DEFAULT_INSTANCE = loadFromConfiguration();

    private final Map<EmergencyLevel, Duration> thresholds;
    private final double approachingRatio;

    private SlaConfig(Map<EmergencyLevel, Duration> thresholds, double approachingRatio) {
        this.thresholds = new EnumMap<>(thresholds);
        this.approachingRatio = approachingRatio;
    }

    public static SlaConfig defaultConfig() {
        return DEFAULT_INSTANCE;
    }

    public static SlaConfig of(Duration criticalThreshold, Duration urgentThreshold, Duration normalThreshold) {
        return of(criticalThreshold, urgentThreshold, normalThreshold, DEFAULT_APPROACHING_RATIO);
    }

    public static SlaConfig of(Duration criticalThreshold, Duration urgentThreshold,
                               Duration normalThreshold, double approachingRatio) {
        validateThreshold(EmergencyLevel.CRITICAL, criticalThreshold);
        validateThreshold(EmergencyLevel.URGENT, urgentThreshold);
        validateThreshold(EmergencyLevel.NORMAL, normalThreshold);
        if (Double.isNaN(approachingRatio) || Double.isInfinite(approachingRatio)
                || approachingRatio <= 0.0 || approachingRatio >= 1.0) {
            throw new IllegalArgumentException("SLA approaching ratio must be strictly between 0.0 and 1.0.");
        }
        Map<EmergencyLevel, Duration> map = new EnumMap<>(EmergencyLevel.class);
        map.put(EmergencyLevel.CRITICAL, criticalThreshold);
        map.put(EmergencyLevel.URGENT, urgentThreshold);
        map.put(EmergencyLevel.NORMAL, normalThreshold);
        return new SlaConfig(map, approachingRatio);
    }

    public Duration getThreshold(EmergencyLevel level) {
        EmergencyLevel effective = level != null ? level : EmergencyLevel.NORMAL;
        return thresholds.get(effective);
    }

    public long getThresholdMinutes(EmergencyLevel level) {
        return getThreshold(level).toMinutes();
    }

    public double getApproachingRatio() {
        return approachingRatio;
    }

    private static void validateThreshold(EmergencyLevel level, Duration threshold) {
        Objects.requireNonNull(threshold, level + " SLA threshold is required.");
        if (threshold.isNegative() || threshold.isZero()) {
            throw new IllegalArgumentException(level + " SLA threshold must be positive.");
        }
    }

    private static SlaConfig loadFromConfiguration() {
        Properties properties = new Properties();
        try (InputStream inputStream = SlaConfig.class.getClassLoader()
                .getResourceAsStream("application.properties")) {
            if (inputStream != null) {
                properties.load(inputStream);
            }
        } catch (IOException ignored) {
            // Fall back to built-in demonstration defaults.
        }
        Path localConfig = Path.of("config", "db.properties");
        if (Files.isRegularFile(localConfig)) {
            try (InputStream inputStream = Files.newInputStream(localConfig)) {
                properties.load(inputStream);
            } catch (IOException ignored) {
                // Fall back to built-in demonstration defaults.
            }
        }
        long criticalMin = parsePositiveLong("SLA_CRITICAL_MINUTES",
                properties.getProperty("sla.critical.minutes"), DEFAULT_CRITICAL_MINUTES);
        long urgentMin = parsePositiveLong("SLA_URGENT_MINUTES",
                properties.getProperty("sla.urgent.minutes"), DEFAULT_URGENT_MINUTES);
        long normalMin = parsePositiveLong("SLA_NORMAL_MINUTES",
                properties.getProperty("sla.normal.minutes"), DEFAULT_NORMAL_MINUTES);
        double ratio = parseRatio("SLA_APPROACHING_RATIO",
                properties.getProperty("sla.approaching.ratio"), DEFAULT_APPROACHING_RATIO);
        return of(Duration.ofMinutes(criticalMin), Duration.ofMinutes(urgentMin),
                Duration.ofMinutes(normalMin), ratio);
    }

    private static long parsePositiveLong(String envName, String propValue, long fallback) {
        String raw = System.getenv(envName);
        if (raw == null || raw.isBlank()) {
            raw = propValue;
        }
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseRatio(String envName, String propValue, double fallback) {
        String raw = System.getenv(envName);
        if (raw == null || raw.isBlank()) {
            raw = propValue;
        }
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            double parsed = Double.parseDouble(raw.trim());
            return (parsed > 0.0 && parsed < 1.0) ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
