package com.codered.model;

import com.codered.enums.EmergencyLevel;
import com.codered.enums.Gender;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

public class Patient {
    private static final AtomicLong SEQUENCE_GENERATOR = new AtomicLong(1L);

    private final String patientId;
    private final long arrivalSequence;
    private String name;
    private int age;
    private Gender gender;
    private String contact;
    private String symptoms;
    private EmergencyLevel emergencyLevel;
    private long arrivalTimeMillis;
    private boolean admitted;
    private String doctorId;

    public Patient(String patientId, String name, int age, Gender gender, String contact,
                   String symptoms, EmergencyLevel emergencyLevel) {
        this.patientId = patientId;
        this.name = name;
        this.age = age;
        this.gender = gender;
        this.contact = contact;
        this.symptoms = symptoms;
        this.emergencyLevel = emergencyLevel;
        this.arrivalTimeMillis = Instant.now().toEpochMilli();
        this.arrivalSequence = SEQUENCE_GENERATOR.getAndIncrement();
        this.admitted = false;
    }

    public String getPatientId() {
        return patientId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getAge() {
        return age;
    }

    public void setAge(int age) {
        this.age = age;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public String getSymptoms() {
        return symptoms;
    }

    public void setSymptoms(String symptoms) {
        this.symptoms = symptoms;
    }

    public EmergencyLevel getEmergencyLevel() {
        return emergencyLevel;
    }

    public void setEmergencyLevel(EmergencyLevel emergencyLevel) {
        this.emergencyLevel = emergencyLevel;
    }

    public long getArrivalTimeMillis() {
        return arrivalTimeMillis;
    }

    public long getArrivalSequence() {
        return arrivalSequence;
    }

    public void setArrivalTimeMillis(long arrivalTimeMillis) {
        this.arrivalTimeMillis = arrivalTimeMillis;
    }

    public boolean isAdmitted() {
        return admitted;
    }

    public void setAdmitted(boolean admitted) {
        this.admitted = admitted;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public void setDoctorId(String doctorId) {
        this.doctorId = doctorId;
    }

    @Override
    public String toString() {
        return "Patient{" +
                "patientId='" + patientId + '\'' +
                ", name='" + name + '\'' +
                ", age=" + age +
                ", gender=" + gender +
                ", emergencyLevel=" + emergencyLevel +
                ", symptoms='" + symptoms + '\'' +
                '}';
    }
}
