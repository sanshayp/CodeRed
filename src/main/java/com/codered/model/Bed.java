package com.codered.model;

import com.codered.enums.BedStatus;

public class Bed {
    private final String bedId;
    private String departmentName;
    private BedStatus status;
    private String patientId;

    public Bed(String bedId, String departmentName) {
        this.bedId = bedId;
        this.departmentName = departmentName;
        this.status = BedStatus.AVAILABLE;
        this.patientId = null;
    }

    public String getBedId() {
        return bedId;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public void setDepartmentName(String departmentName) {
        this.departmentName = departmentName;
    }

    public BedStatus getStatus() {
        return status;
    }

    public void setStatus(BedStatus status) {
        this.status = status;
    }

    public String getPatientId() {
        return patientId;
    }

    public void setPatientId(String patientId) {
        this.patientId = patientId;
    }

    public boolean isAvailable() {
        return status == BedStatus.AVAILABLE;
    }

    @Override
    public String toString() {
        return "Bed{" +
                "bedId='" + bedId + '\'' +
                ", departmentName='" + departmentName + '\'' +
                ", status=" + status +
                ", patientId='" + patientId + '\'' +
                '}';
    }
}
