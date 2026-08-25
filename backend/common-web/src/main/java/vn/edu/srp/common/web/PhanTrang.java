package vn.edu.srp.common.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Doc tham so phan trang tu query string, kem gioi han an toan. */
public final class PhanTrang {

    /** Tran cung: client gui size=100000 thi cung khong keo duoc ca bang ve mot lan. */
    private static final int SIZE_TOI_DA = 200;
    private static final int SIZE_MAC_DINH = 20;

    private PhanTrang() {
    }

    public static Pageable doc(Integer page, Integer size, Sort sort) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size < 1 ? SIZE_MAC_DINH : Math.min(size, SIZE_TOI_DA);
        return PageRequest.of(p, s, sort);
    }
}
