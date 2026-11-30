package vn.edu.srp.access.util;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import vn.edu.srp.access.entity.GateCamera;

/** Mat khau camera quet mat (GateCamera) nam trong URL RTSP — API cong khai khong bao gio tra no ra. */
public final class RtspUrls {

    static final String CHE = "***";
    // Mat khau = moi thu tu dau ':' sau ten dang nhap toi dau '@' CUOI CUNG: mat khau co '@' van che du.
    private static final Pattern URL = Pattern.compile("^(rtsp://[^:/@]+):(.*)@([^@]*)$");

    private static final Pattern TAI_KHOAN = Pattern.compile("^(rtsp://)([^:/@]+):(.*)@([^@]*)$");

    private RtspUrls() { }

    /**
     * Tai khoan/mat khau duoc luu NGUYEN VAN; mat khau co '?', '#', '/'... thi go2rtc/ffmpeg cat
     * URL sai cho. Percent-encode lai (giong ma_hoa_tai_khoan_rtsp ben ai-service); decode truoc
     * de URL da ma hoa san khong bi ma hoa hai lan.
     */
    public static String maHoaTaiKhoan(String url) {
        if (url == null) return null;
        Matcher m = TAI_KHOAN.matcher(url);
        return m.matches() ? m.group(1) + ma(m.group(2)) + ":" + ma(m.group(3)) + "@" + m.group(4) : url;
    }

    private static String ma(String s) {
        // URLDecoder doi '+' thanh dau cach, URLEncoder doi dau cach thanh '+': giu nguyen nghia '+' va ' '.
        String goc = URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        return URLEncoder.encode(goc, StandardCharsets.UTF_8).replace("+", "%20");
    }

    public static String che(String url) {
        if (url == null) return null;
        Matcher m = URL.matcher(url);
        return m.matches() ? m.group(1) + ":" + CHE + "@" + m.group(3) : url;
    }

    /** URL van con "***" o cho mat khau — khong co mat khau cu de thay vao. */
    public static boolean conChe(String url) {
        if (url == null) return false;
        Matcher m = URL.matcher(url);
        return m.matches() && CHE.equals(m.group(2));
    }

    /** Form sua camera gui lai URL da che -> giu mat khau cu, doi phan con lai. */
    public static String giuMatKhau(String moi, String cu) {
        if (moi == null || cu == null) return moi;
        Matcher mm = URL.matcher(moi);
        Matcher mc = URL.matcher(cu);
        if (mm.matches() && CHE.equals(mm.group(2)) && mc.matches()) {
            return mm.group(1) + ":" + mc.group(2) + "@" + mm.group(3);
        }
        return moi;
    }
}
