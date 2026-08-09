package vn.edu.srp.identity.dto;

import java.util.List;
import java.util.UUID;

public record RegisterResponse(UUID id, String username, List<String> roles) {
}
