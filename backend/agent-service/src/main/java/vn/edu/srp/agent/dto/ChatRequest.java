package vn.edu.srp.agent.dto;

import jakarta.validation.constraints.NotBlank;

public record ChatRequest(String conversationId, @NotBlank String message) {}
