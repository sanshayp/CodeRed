package com.codered.enums;

public enum EmergencyLevel {
    CRITICAL(1),
    URGENT(2),
    NORMAL(3);

    private final int priorityRank;

    EmergencyLevel(int priorityRank) {
        this.priorityRank = priorityRank;
    }

    public int getPriorityRank() {
        return priorityRank;
    }
}
