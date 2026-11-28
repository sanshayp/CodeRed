package com.codered.analytics;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.model.Admission;
import com.codered.model.Bed;
import com.codered.model.Patient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

        public Overview(long totalPatients, long criticalPatients, long urgentPatients, long normalPatients,
                        double averageWaitingMinutes, long occupiedBeds, long availableBeds,
                        double bedOccupancyRate, long totalAdmissions, long totalDischarges) {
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
    }

    public static Overview generateOverview(List<Patient> patients, List<Admission> admissions, List<Bed> beds) {
        long criticalPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.CRITICAL)
                .count();
        long urgentPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.URGENT)
                .count();
        long normalPatients = patients.stream()
                .filter(patient -> patient.getEmergencyLevel() == EmergencyLevel.NORMAL)
                .count();

        Set<String> activelyAdmittedPatientIds = admissions.stream()
                .filter(Admission::isActive)
                .map(Admission::getPatientId)
                .collect(Collectors.toSet());
        Instant now = Instant.now();
        double averageWaitingMinutes = patients.stream()
                .filter(patient -> !patient.isAdmitted() && !activelyAdmittedPatientIds.contains(patient.getPatientId()))
                .mapToLong(patient -> Math.max(0,
                        Duration.between(Instant.ofEpochMilli(patient.getArrivalTimeMillis()), now).toMinutes()))
                .average()
                .orElse(0.0);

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
                averageWaitingMinutes,
                occupiedBeds,
                availableBeds,
                bedOccupancyRate,
                totalAdmissions,
                totalDischarges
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
                "average_waiting_minutes," + overview.getAverageWaitingMinutes(),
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
