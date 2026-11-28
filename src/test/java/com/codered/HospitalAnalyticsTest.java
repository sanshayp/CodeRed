package com.codered;

import com.codered.analytics.HospitalAnalytics;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Admission;
import com.codered.model.Patient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HospitalAnalyticsTest {
    @Test
    void averageWaitingTimeExcludesPatientsWithActiveAdmissions() {
        Patient waiting = patient("P-1", EmergencyLevel.CRITICAL, false, 15);
        Patient activelyAdmitted = patient("P-2", EmergencyLevel.URGENT, false, 60);
        Admission activeAdmission = new Admission(
                "ADM-1", "P-2", "D-1", "B-1", EmergencyLevel.URGENT);

        HospitalAnalytics.Overview overview = HospitalAnalytics.generateOverview(
                List.of(waiting, activelyAdmitted), List.of(activeAdmission), List.of());

        assertEquals(1, overview.getCriticalPatients());
        assertEquals(1, overview.getUrgentPatients());
        assertEquals(15.0, overview.getAverageWaitingMinutes(), 1.0);
    }

    private Patient patient(String id, EmergencyLevel severity, boolean admitted, long minutesAgo) {
        Patient patient = new Patient(id, id, 25, Gender.OTHER, "", "Test", severity);
        patient.setArrivalTimeMillis(System.currentTimeMillis() - minutesAgo * 60_000);
        patient.setAdmitted(admitted);
        return patient;
    }
}
