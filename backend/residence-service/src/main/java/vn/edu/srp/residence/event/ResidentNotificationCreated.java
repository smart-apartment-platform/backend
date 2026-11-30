package vn.edu.srp.residence.event;

import java.util.UUID;

/**
 * Su kien domain: vua luu mot resident_notification moi (P1 #2). Phat tu chinh entity qua
 * {@code @DomainEvents} khi repository save/saveAll, nen moi noi tao thong bao deu di qua day
 * ma khong phai goi mail o tung nghiep vu. Mang du lieu (khong chi id) de listener sau commit
 * khong phai doc lai bang thong bao.
 */
public record ResidentNotificationCreated(UUID notificationId, String audience, UUID userId, String apartmentCode,
                                          String title, String content, String type) {
}
