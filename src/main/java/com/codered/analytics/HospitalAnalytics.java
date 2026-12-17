package com.codered.analytics;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.model.Admission;
import com.codered.model.Bed;
import com.codered.model.Patient;
import com.codered.service.WaitTimeSlaMonitor;
import com.codered.util.SlaConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class HospitalAnalytics {
    public static class Overview {
        private final long totalPatients;
        private final long criticalPatients;
        private final long urgentPatients;
        private final long normalPatients;
        private final double averageWaitingMinutes;
        private final long occupiedBeds;
        private final long availableBeds;
        private final double bedOccupancyRate;
        private final long totalAdmissions;
        private final long totalDischarges;
        private final long waitingPatients;
        private final double maxWaitingMinutes;
        private final long approachingSlaCount;
        private final long breachedSlaCount;
        private final double slaCompliancePercentage;
        private final long historicalAdmittedCount;
        private final double historicalAverageWaitMinutes;

        public Overview(long totalPatients, long criticalPatients, long urgentPatients, long normalPatients,
                        double averageWaitingMinutes, long occupiedBeds, long availableBeds,
                        double bedOccupancyRate, long totalAdmissions, long totalDischarges) {
            this(totalPatients, criticalPatients, urgentPatients, normalPatients,
                    averageWaitingMinutes, occupiedBeds, availableBeds, bedOccupancyRate,
                    totalAdmissions, totalDischarges, 0, 0.0, 0, 0, 0.0, 0, 0.0);
        }

        public Overview(long totalPatients, long criticalPatients, long urgentPatients, long normalPatients,
                        double averageWaitingMinutes, long occupiedBeds, long availableBeds,
                        double bedOccupancyRate, long totalAdmissions, long totalDischarges,
                        long waitingPatients, double maxWaitingMinutes, long approachingSlaCount,
                        long breachedSlaCount, double slaCompliancePercentage,
                        long historicalAdmittedCount, double historicalAverageWaitMinutes) {
            this.totalPatients = totalPatients;
            this.criticalPatients = criticalPatients;
            this.urgentPatients = urgentPatients;
            this.normalPatients = normalPatients;
            this.averageWaitingMinutes = averageWaitingMinutes;
            this.occupiedBeds = occupiedBeds;
            this.availableBeds = availableBeds;
            this.bedOccupancyRate = bedOccupancyRate;
            this.totalAdmissions = totalAdmissions;
            this.totalDischarges = totalDischarges;
            this.waitingPatients = waitingPatients;
            this.maxWaitingMinutes = maxWaitingMinutes;
            this.approachingSlaCount = approachingSlaCount;
            this.breachedSlaCount = breachedSlaCount;
            this.slaCompliancePercentage = slaCompliancePercentage;
            this.historicalAdmittedCount = historicalAdmittedCount;
            this.historicalAverageWaitMinutes = historicalAverageWaitMinutes;
        }

        public long getTotalPatients() {
            return totalPatients;
        }

        public long getCriticalPatients() {
            return criticalPatients;
        }

        public long getUrgentPatients() {
            return urgentPatients;
        }

        public long getNormalPatients() {
            return normalPatients;
        }

        public double getAverageWaitingMinutes() {
            return averageWaitingMinutes;
        }

        public long getOccupiedBeds() {
            return occupiedBeds;
        }

        public long getAvailableBeds() {
            return availableBeds;
        }

        public double getBedOccupancyRate() {
            return bedOccupancyRate;
        }

        public long getTotalAdmissions() {
            return totalAdmissions;
        }

        public long getTotalDischarges() {
            return totalDischarges;
        }

        public long getWaitingPatients() {
            return waitingPatients;
        }

        public double getMaxWaitingMinutes() {
            return maxWaitingMinutes;
        }

        public long getApproachingSlaCount() {
            return approachingSlaCount;
        }

        public long getBreachedSlaCount() {
            return breachedSlaCount;
        }

        public double getSlaCompliancePercentage() {
            return slaCompliancePercentage;
        }

        public long getHistoricalAdmittedCount() {
            return historicalAdmittedCount;
        }

        public double getHistoricalAverageWaitMinutes() {
            return historicalAverageWaitMinutes;
        }
    }

    public static Overview generateOverview(List<Patient> patients, List<Admission> admissions, List<Bed> beds) {
        return generateOverview(patients, admissions, beds, SlaConfig.defaultConfig(), Instant.now());
    }

    public static Overview generateOverview(List<Patient> patients, List<Admission> admissions, List<Bed> beds,
                                            SlaConfig slaConfig, Instant now) {
        long criticalPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.CRITICAL)
                .count();
        long urgentPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.URGENT)
                .count();
        long normalPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.NORMAL)
                .count();

        WaitTimeSlaMonitor.SlaSummary slaSummary =
                WaitTimeSlaMonitor.summarize(patients, admissions, slaConfig, now);

        Map<String, Patient> patientsById = patients.stream()
                .collect(Collectors.toMap(Patient::getPatientId, p -> p, (first, ignored) -> first));
        List<Double> historicalWaits = admissions.stream()
                .filter(a -> patientsById.containsKey(a.getPatientId()) && a.getAdmittedAt() != null)
                .map(a -> {
                    Instant arrival = Instant.ofEpochMilli(patientsById.get(a.getPatientId()).getArrivalTimeMillis());
                    Instant admitted = a.getAdmittedAt().atZone(ZoneId.systemDefault()).toInstant();
                    return Math.max(0L, Duration.between(arrival, admitted).toMillis()) / 60_000.0;
                })
                .toList();
        double historicalAvgWait = historicalWaits.isEmpty()
                ? 0.0
                : historicalWaits.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);

        long occupiedBeds = beds.stream().filter(bed -> bed.getStatus() == BedStatus.OCCUPIED).count();
        long availableBeds = beds.stream().filter(bed -> bed.getStatus() == BedStatus.AVAILABLE).count();
        double bedOccupancyRate = beds.isEmpty() ? 0.0 : (occupiedBeds * 100.0) / beds.size();

        long totalAdmissions = admissions.stream().filter(Admission::isActive).count();
        long totalDischarges = admissions.stream().filter(admission -> !admission.isActive()).count();

        return new Overview(
                patients.size(),
                criticalPatients,
                urgentPatients,
                normalPatients,
                slaSummary.averageWaitingMinutes(),
                occupiedBeds,
                availableBeds,
                bedOccupancyRate,
                totalAdmissions,
                totalDischarges,
                slaSummary.waitingCount(),
                slaSummary.maxWaitingMinutes(),
                slaSummary.approachingCount(),
                slaSummary.breachedCount(),
                slaSummary.slaCompliancePercentage(),
                historicalWaits.size(),
                historicalAvgWait
        );
    }

    public static void exportCsv(Path outputPath, Overview overview) throws IOException {
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        String content = String.join(System.lineSeparator(),
                "metric,value",
                "total_patients," + overview.getTotalPatients(),
                "critical_patients," + overview.getCriticalPatients(),
                "urgent_patients," + overview.getUrgentPatients(),
                "normal_patients," + overview.getNormalPatients(),
                "waiting_patients," + overview.getWaitingPatients(),
                "average_waiting_minutes," + overview.getAverageWaitingMinutes(),
                "max_waiting_minutes," + overview.getMaxWaitingMinutes(),
                "approaching_sla_cases," + overview.getApproachingSlaCount(),
                "breached_sla_cases," + overview.getBreachedSlaCount(),
                "sla_compliance_percentage," + overview.getSlaCompliancePercentage(),
                "historical_admitted_count," + overview.getHistoricalAdmittedCount(),
                "historical_average_wait_minutes," + overview.getHistoricalAverageWaitMinutes(),
                "occupied_beds," + overview.getOccupiedBeds(),
                "available_beds," + overview.getAvailableBeds(),
                "bed_occupancy_rate," + overview.getBedOccupancyRate(),
                "total_admissions," + overview.getTotalAdmissions(),
                "total_discharges," + overview.getTotalDischarges()
        );

        Files.writeString(outputPath, content);
    }

    public static Map<String, Long> patientCountsBySeverity(List<Patient> patients) {
        return patients.stream()
                .collect(Collectors.groupingBy(patient -> patient.getEmergencyLevel().name(), Collectors.counting()));
    }
}
