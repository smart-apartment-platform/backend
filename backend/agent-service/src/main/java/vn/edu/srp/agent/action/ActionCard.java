package vn.edu.srp.agent.action;

import java.time.Instant;
import java.util.List;

public record ActionCard(String actionId, String tieuDe, List<String> dongMoTa, Instant hetHanLuc) {}
