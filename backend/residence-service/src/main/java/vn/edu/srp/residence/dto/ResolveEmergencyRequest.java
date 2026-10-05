package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.Size;

public record ResolveEmergencyRequest(@Size(max = 1000) String note) {}
