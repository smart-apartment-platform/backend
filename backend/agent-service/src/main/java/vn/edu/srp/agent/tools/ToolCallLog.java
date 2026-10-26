package vn.edu.srp.agent.tools;

public record ToolCallLog(String name, String args, String resultSummary, long ms, String status) {}
