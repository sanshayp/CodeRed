package com.codered.service;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.SlaState;
import com.codered.model.Admission;
import com.codered.model.Patient;
import com.codered.util.SlaConfig;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Evaluates waiting durations and wait-time SLA states for currently waiting patients.
 * SLA monitoring is purely observational and never alters clinical triage severity.
 */
public final class WaitTimeSlaMonitor {

    private WaitTimeSlaMonitor() {
    }

    public static PatientSlaStatus evaluatePatient(Patient patient, SlaConfig config, Instant now) {
        Objects.requireNonNull(patient, "Patient is required.");
        SlaConfig effectiveConfig = config != null ? config : SlaConfig.defaultConfig();
        Instant effectiveNow = now != null ? now : Instant.now();

        long elapsedMillis = Math.max(0L, effectiveNow.toEpochMilli() - patient.getArrivalTimeMillis());
        Duration elapsed = Duration.ofMillis(elapsedMillis);
        Duration threshold = effectiveConfig.getThreshold(patient.getEmergencyLevel());
        long thresholdMillis = threshold.toMillis();
        double approachingMillis = thresholdMillis * effectiveConfig.getApproachingRatio();

        SlaState state;
        if (elapsedMillis >= thresholdMillis) {
            state = SlaState.BREACHED;
        } else if (elapsedMillis >= approachingMillis) {
            state = SlaState.APPROACHING;
        } else {
            state = SlaState.NORMAL;
        }

        return new PatientSlaStatus(patient, elapsed, threshold, state);
    }

    public static List<Patient> filterCurrentlyWaiting(List<Patient> patients, List<Admission> admissions) {
        Set<String> activelyAdmittedIds = admissions.stream()
                .filter(Admission::isActive)
                .map(Admission::getPatientId)
                .collect(Collectors.toSet());
        Set<String> dischargedOnlyIds = admissions.stream()
                .filter(admission -> !admission.isActive())
                .map(Admission::getPatientId)
                .filter(id -> !activelyAdmittedIds.contains(id))
                .collect(Collectors.toSet());

        return patients.stream()
                .filter(patient -> !patient.isAdmitted()
                        && !activelyAdmittedIds.contains(patient.getPatientId())
                        && !dischargedOnlyIds.contains(patient.getPatientId()))
                .toList();
    }

    public static SlaSummary summarize(List<Patient> patients, List<Admission> admissions,
                                       SlaConfig config, Instant now) {
        SlaConfig effectiveConfig = config != null ? config : SlaConfig.defaultConfig();
        Instant effectiveNow = now != null ? now : Instant.now();

        List<Patient> waiting = filterCurrentlyWaiting(patients, admissions);
        List<PatientSlaStatus> statuses = new ArrayList<>(waiting.size());
        long approaching = 0;
        long breached = 0;
        long criticalWaiting = 0;
        long withinThreshold = 0;
        double totalWaitMinutes = 0.0;
        double maxWaitMinutes = 0.0;
        PatientSlaStatus mostOverdue = null;

        for (Patient patient : waiting) {
            PatientSlaStatus status = evaluatePatient(patient, effectiveConfig, effectiveNow);
            statuses.add(status);

            double waitMinutes = status.elapsed().toMillis() / 60_000.0;
            totalWaitMinutes += waitMinutes;
            if (waitMinutes > maxWaitMinutes) {
                maxWaitMinutes = waitMinutes;
            }
            if (patient.getEmergencyLevel() == EmergencyLevel.CRITICAL) {
                criticalWaiting++;
            }
            switch (status.state()) {
                case NORMAL -> withinThreshold++;
                case APPROACHING -> {
                    approaching++;
                    withinThreshold++;
                }
                case BREACHED -> breached++;
            }
            if (mostOverdue == null || compareOverdue(status, mostOverdue) > 0) {
                mostOverdue = status;
            }
        }

        double avgWaitMinutes = waiting.isEmpty() ? 0.0 : totalWaitMinutes / waiting.size();
        double compliancePct = waiting.isEmpty() ? 0.0 : (withinThreshold * 100.0) / waiting.size();

        return new SlaSummary(
                waiting.size(),
                approaching,
                breached,
                criticalWaiting,
                avgWaitMinutes,
                maxWaitMinutes,
                compliancePct,
                mostOverdue,
                statuses
        );
    }

    public static String formatDuration(Duration duration) {
        long totalMinutes = Math.max(0L, duration.toMinutes());
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        return hours == 0 ? minutes + "m" : hours + "h " + minutes + "m";
    }

    public static Comparator<PatientSlaStatus> queueOrderComparator() {
        return Comparator
                .comparingInt((PatientSlaStatus s) -> s.patient().getEmergencyLevel().getPriorityRank())
                .thenComparingInt(s -> slaRank(s.state()))
                .thenComparingLong(s -> s.patient().getArrivalTimeMillis())
                .thenComparingLong(s -> s.patient().getArrivalSequence());
    }

    private static int slaRank(SlaState state) {
        return switch (state) {
            case BREACHED -> 0;
            case APPROACHING -> 1;
            case NORMAL -> 2;
        };
    }

    private static int compareOverdue(PatientSlaStatus candidate, PatientSlaStatus current) {
        double candidateRatio = candidate.utilizationRatio();
        double currentRatio = current.utilizationRatio();
        int ratioCmp = Double.compare(candidateRatio, currentRatio);
        if (ratioCmp != 0) {
            return ratioCmp;
        }
        return candidate.elapsed().compareTo(current.elapsed());
    }

    public record PatientSlaStatus(
            Patient patient,
            Duration elapsed,
            Duration threshold,
            SlaState state
    ) {
        public double utilizationRatio() {
            return threshold.toMillis() == 0 ? 0.0 : (double) elapsed.toMillis() / threshold.toMillis();
        }
    }

    public record SlaSummary(
            long waitingCount,
            long approachingCount,
            long breachedCount,
            long criticalWaitingCount,
            double averageWaitingMinutes,
            double maxWaitingMinutes,
            double slaCompliancePercentage,
            PatientSlaStatus mostOverdue,
            List<PatientSlaStatus> waitingStatuses
    ) {
    }
}
