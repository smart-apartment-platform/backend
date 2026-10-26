package vn.edu.srp.billing.dto;

import java.time.Instant;

/** Mot lan tu tao hoa don hang thang (#4). trigger: AUTO (cron) | MANUAL (bam "Chay ngay"). */
public record AutoRunResponse(String period, Instant startedAt, Instant finishedAt,
                              Integer createdCount, Integer skippedCount, String error, String trigger) { }
