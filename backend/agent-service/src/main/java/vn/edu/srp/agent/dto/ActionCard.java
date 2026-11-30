package vn.edu.srp.agent.dto;

import java.time.Instant;
import java.util.List;

public record ActionCard(String actionId, String tieuDe, List<String> dongMoTa, Instant hetHanLuc) {}
