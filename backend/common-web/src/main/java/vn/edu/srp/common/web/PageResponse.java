package vn.edu.srp.common.web;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * Mot trang ket qua, dung chung cho moi endpoint liet ke.
 *
 * <p>Truoc day cac endpoint tra thang mot mang: kich thuoc phan hoi va bo nho tang theo so
 * ban ghi, va frontend khong co cach nao lat trang. Dinh dang nay co y giong nhau o moi
 * dich vu de client chi phai hoc mot lan.
 *
 * @param items   ban ghi cua trang hien tai
 * @param page    so trang, bat dau tu 0
 * @param size    so ban ghi moi trang
 * @param total   TONG so ban ghi thoa dieu kien (khong phai so ban ghi cua trang nay)
 * @param pages   tong so trang
 */
public record PageResponse<T>(List<T> items, int page, int size, long total, int pages) {

    public static <E, T> PageResponse<T> from(Page<E> trang, Function<E, T> doi) {
        return new PageResponse<>(trang.getContent().stream().map(doi).toList(),
                trang.getNumber(), trang.getSize(), trang.getTotalElements(), trang.getTotalPages());
    }
}
