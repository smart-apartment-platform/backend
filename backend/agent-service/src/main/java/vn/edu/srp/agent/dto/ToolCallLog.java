package vn.edu.srp.agent.dto;

public record ToolCallLog(String name, String args, String resultSummary, long ms, String status) {}
