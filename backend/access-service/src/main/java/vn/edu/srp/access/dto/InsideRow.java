package vn.edu.srp.access.dto;

import java.time.Instant;
import vn.edu.srp.access.repository.AccessEventRepository;

/** Projection cua AccessEventRepository.findInside(). validTo null khi visitor_read khong con hang. */
public record InsideRow(String code, String fullName, String apartmentCode, Instant enteredAt, Instant validTo,
                        boolean quaDem) {
}
