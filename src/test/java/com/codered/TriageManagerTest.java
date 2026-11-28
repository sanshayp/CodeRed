package com.codered;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Patient;
import com.codered.service.TriageManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class TriageManagerTest {
    @Test
    void triageQueuePrioritizesCriticalPatients() {
        TriageManager triageManager = new TriageManager();

        Patient normal = new Patient("P-1", "Alice", 22, Gender.FEMALE, "123", "Fever", EmergencyLevel.NORMAL);
        Patient critical = new Patient("P-2", "Bob", 35, Gender.MALE, "456", "Chest pain", EmergencyLevel.CRITICAL);
        Patient urgent = new Patient("P-3", "Cara", 41, Gender.FEMALE, "789", "Severe bleeding", EmergencyLevel.URGENT);

        triageManager.enqueuePatient(normal);
        triageManager.enqueuePatient(critical);
        triageManager.enqueuePatient(urgent);

        Patient next = triageManager.pollNextPatient();
        assertNotNull(next);
        assertEquals("P-2", next.getPatientId());
    }

    @Test
    void sameSeverityUsesArrivalTimeTieBreaker() {
        TriageManager triageManager = new TriageManager();

        Patient first = new Patient("P-10", "Ana", 30, Gender.FEMALE, "111", "Pain", EmergencyLevel.URGENT);
        Patient second = new Patient("P-11", "Ben", 24, Gender.MALE, "222", "Pain", EmergencyLevel.URGENT);

        triageManager.enqueuePatient(second);
        triageManager.enqueuePatient(first);

        Patient next = triageManager.pollNextPatient();
        assertNotNull(next);
        assertEquals("P-10", next.getPatientId());
    }
}
