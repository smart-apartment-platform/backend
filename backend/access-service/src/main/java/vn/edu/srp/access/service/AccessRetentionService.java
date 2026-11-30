package vn.edu.srp.access.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import vn.edu.srp.access.repository.AccessEventRepository;

/**
 * Don nhat ky ra vao qua han luu tru (bang {@code access.access_event}).
 *
 * <p>VI SAO CAN: kiosk quet mat ghi lien tuc, con bang nay khong co gi tu don. De nguyen
 * thi no chi phinh mai. Ngoai dung luong, giu nhat ky di lai cua cu dan lau hon muc can
 * thiet con la mot rui ro rieng: du lieu cang nhieu thi ro ro cang dat.
 *
 * <p>DAY LA LENH XOA, khong hoan lai duoc. Vi vay:
 * <ul>
 *   <li>moc thoi gian tinh MOT lan o day roi truyen xuong truy van, khong de truy van tu
 *       goi {@code now()} — doc log la biet chinh xac lan chay do da cat o dau;</li>
 *   <li>moi lan chay deu ghi log so dong va moc, ke ca khi khong xoa dong nao.</li>
 * </ul>
 *
 * <p>3h30 sang: gio it nguoi ra vao nhat, nen mot cau DELETE lon khong dam vao luot quet
 * that. Gio Viet Nam chu khong phai gio may chu — may chu chay UTC thi "moi ngay mot lan"
 * van dung, nhung lai roi vao 10h30 sang.
 */
@Service
public class AccessRetentionService {

    private static final Logger log = LoggerFactory.getLogger(AccessRetentionService.class);

    private final AccessEventRepository events;

    @Value("${access.retention-days:30}")
    private int soNgayGiu;

    public AccessRetentionService(AccessEventRepository events) {
        this.events = events;
    }

    /** @return so dong da xoa — de test doc duoc con so do, khong chi doc log. */
    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public int donNhatKyQuaHan() {
        Instant moc = Instant.now().minus(soNgayGiu, ChronoUnit.DAYS);
        int soDong = events.xoaCuHon(moc);
        log.info("Don nhat ky ra vao: xoa {} dong co occurred_at truoc {} (han luu tru {} ngay)",
                soDong, moc, soNgayGiu);
        return soDong;
    }
}
