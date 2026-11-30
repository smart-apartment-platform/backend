package vn.edu.srp.residence.entity;

import java.util.Set;

/** Vong doi mot ca khan cap: NEW -> ACKNOWLEDGED -> RESOLVED, hoac NEW -> CANCELLED. */
public enum EmergencyStatus {
    NEW, ACKNOWLEDGED, RESOLVED, CANCELLED;

    /** Ca "dang mo": con hien tren banner bao ve va chan cu dan bao them ca thu hai. */
    public static final Set<EmergencyStatus> OPEN = Set.of(NEW, ACKNOWLEDGED);
}
