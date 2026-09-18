package vn.edu.srp.residence.dto;

import java.time.Instant;
import java.util.List;

/**
 * Ket qua dang ky khuon mat tra ve cho Frontend.
 *
 * <p>{@code rejected} giu nguyen chi so anh ma nguoi dung gui len (dem tu 0) de
 * giao dien danh dau dung tam anh bi loai, kem ly do cu the.
 */
public record FaceEnrollResult(int enrolled, List<Rejected> rejected,
                               double qualityAvg, Instant enrolledAt) {

    public record Rejected(int index, String reason) { }
}
