package com.codered;

import com.codered.enums.BedStatus;
import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;
import com.codered.model.Bed;
import com.codered.model.Patient;
import com.codered.service.BedManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class BedManagerTest {
    @Test
    void allocateBedAssignsTheFirstAvailableBed() throws InterruptedException {
        BedManager bedManager = new BedManager();
        Bed bed = new Bed("B-1", "Emergency Ward");
        bedManager.addBed(bed);

        Patient patient = new Patient("P-99", "John", 40, Gender.MALE, "999", "Head injury", EmergencyLevel.CRITICAL);
        Bed allocated = bedManager.allocateBed(patient);

        assertNotNull(allocated);
        assertEquals(BedStatus.OCCUPIED, allocated.getStatus());
        assertEquals("P-99", allocated.getPatientId());
    }

    @Test
    void releaseBedClearsThePatientAndMakesTheBedReusable() throws InterruptedException {
        BedManager bedManager = new BedManager();
        Bed bed = new Bed("B-2", "ICU");
        bedManager.addBed(bed);

        Patient patient = new Patient("P-98", "Maria", 27, Gender.FEMALE, "555-0102", "Fracture", EmergencyLevel.URGENT);
        bedManager.allocateBed(patient);

        bedManager.releaseBed("B-2");

        assertEquals(BedStatus.AVAILABLE, bed.getStatus());
        assertEquals(null, bed.getPatientId());

        Bed reallocated = bedManager.allocateBed(patient);
        assertEquals("B-2", reallocated.getBedId());
        assertEquals(BedStatus.OCCUPIED, reallocated.getStatus());
    }
}
