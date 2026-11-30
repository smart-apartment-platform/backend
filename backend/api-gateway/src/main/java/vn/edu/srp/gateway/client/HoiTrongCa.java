package vn.edu.srp.gateway.client;

import reactor.core.publisher.Mono;

/** Hoi access-service: nguoi nay co dang trong ca khong (spec Q5). Tach interface de test thay duoc. */
@FunctionalInterface
public interface HoiTrongCa {

    record KetQua(boolean dangTrongCa, boolean batBuoc) { }

    Mono<KetQua> hoi(String userId);
}
