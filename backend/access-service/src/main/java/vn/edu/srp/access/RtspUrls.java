package vn.edu.srp.access;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mat khau camera quet mat (GateCamera) nam trong URL RTSP — API cong khai khong bao gio tra no ra. */
final class RtspUrls {

    static final String CHE = "***";
    // Mat khau = moi thu tu dau ':' sau ten dang nhap toi dau '@' CUOI CUNG: mat khau co '@' van che du.
    private static final Pattern URL = Pattern.compile("^(rtsp://[^:/@]+):(.*)@([^@]*)$");

    private RtspUrls() { }

    static String che(String url) {
        if (url == null) return null;
        Matcher m = URL.matcher(url);
        return m.matches() ? m.group(1) + ":" + CHE + "@" + m.group(3) : url;
    }

    /** URL van con "***" o cho mat khau — khong co mat khau cu de thay vao. */
    static boolean conChe(String url) {
        if (url == null) return false;
        Matcher m = URL.matcher(url);
        return m.matches() && CHE.equals(m.group(2));
    }

    /** Form sua camera gui lai URL da che -> giu mat khau cu, doi phan con lai. */
    static String giuMatKhau(String moi, String cu) {
        if (moi == null || cu == null) return moi;
        Matcher mm = URL.matcher(moi);
        Matcher mc = URL.matcher(cu);
        if (mm.matches() && CHE.equals(mm.group(2)) && mc.matches()) {
            return mm.group(1) + ":" + mc.group(2) + "@" + mm.group(3);
        }
        return moi;
    }
}
