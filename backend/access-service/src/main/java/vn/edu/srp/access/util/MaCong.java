package vn.edu.srp.access.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Sinh ma cong tu ten: bo dau tieng Viet (ca d/D gach), chu hoa, ky tu ngoai [A-Z0-9] thanh
 * '_', gop '_' lien nhau, bo '_' dau/cuoi, cat 50. Trung thi them _2, _3...
 * Vd "Cổng chính" -> CONG_CHINH.
 */
public final class MaCong {

    static final int DO_DAI = 50;
    private static final String MAC_DINH = "CONG";

    private MaCong() { }

    static String tuTen(String ten) {
        String s = ten == null ? "" : ten.replace('đ', 'd').replace('Đ', 'D');
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        s = catVaBoGach(s, DO_DAI);
        return s.isEmpty() ? MAC_DINH : s;
    }

    /** daCo: ma da duoc cong khac dung chua. */
    public static String sinh(String ten, Predicate<String> daCo) {
        String goc = tuTen(ten);
        if (!daCo.test(goc)) return goc;
        for (int n = 2; ; n++) {
            String duoi = "_" + n;
            String ma = catVaBoGach(goc, DO_DAI - duoi.length()) + duoi;
            if (!daCo.test(ma)) return ma;
        }
    }

    private static String catVaBoGach(String s, int max) {
        String t = s.length() > max ? s.substring(0, max) : s;
        int dau = 0;
        int cuoi = t.length();
        while (dau < cuoi && t.charAt(dau) == '_') dau++;
        while (cuoi > dau && t.charAt(cuoi - 1) == '_') cuoi--;
        return t.substring(dau, cuoi);
    }
}
