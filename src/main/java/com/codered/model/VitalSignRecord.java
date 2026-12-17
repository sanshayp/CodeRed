package com.codered.model;

import java.time.LocalDateTime;

/**
 * Immutable historical vital-sign measurement for a patient.
 */
public class VitalSignRecord {
    private final String vitalId;
    private final String patientId;
    private final int heartRate;
    private final int systolicBp;
    private final int diastolicBp;
    private final double temperatureCelsius;
    private final int oxygenSaturation;
    private final int respiratoryRate;
    private final LocalDateTime recordedAt;

    public VitalSignRecord(String vitalId, String patientId, int heartRate, int systolicBp, int diastolicBp,
                           double temperatureCelsius, int oxygenSaturation, int respiratoryRate) {
        this(vitalId, patientId, heartRate, systolicBp, diastolicBp, temperatureCelsius, oxygenSaturation,
                respiratoryRate, LocalDateTime.now());
    }

    public VitalSignRecord(String vitalId, String patientId, int heartRate, int systolicBp, int diastolicBp,
                           double temperatureCelsius, int oxygenSaturation, int respiratoryRate,
                           LocalDateTime recordedAt) {
        this.vitalId = vitalId;
        this.patientId = patientId;
        this.heartRate = heartRate;
        this.systolicBp = systolicBp;
        this.diastolicBp = diastolicBp;
        this.temperatureCelsius = temperatureCelsius;
        this.oxygenSaturation = oxygenSaturation;
        this.respiratoryRate = respiratoryRate;
        this.recordedAt = recordedAt != null ? recordedAt : LocalDateTime.now();
    }

    public String getVitalId() {
        return vitalId;
    }

    public String getPatientId() {
        return patientId;
    }

    public int getHeartRate() {
        return heartRate;
    }

    public int getSystolicBp() {
        return systolicBp;
    }

    public int getDiastolicBp() {
        return diastolicBp;
    }

    public String getBloodPressureDisplay() {
        return systolicBp + "/" + diastolicBp + " mmHg";
    }

    public double getTemperatureCelsius() {
        return temperatureCelsius;
    }

    public int getOxygenSaturation() {
        return oxygenSaturation;
    }

    public int getRespiratoryRate() {
        return respiratoryRate;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }
}
