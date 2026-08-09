package vn.edu.srp.identity.dto;

import java.util.List;

public record MeResponse(String userId, String username, List<String> roles) {
}
