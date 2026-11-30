package vn.edu.srp.residence.exception;

import org.springframework.http.HttpStatus;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.util.List;

/**
 * Loi dang ky khuon mat co kem ly do TUNG ANH — client can danh dau dung tam anh bi loai.
 *
 * <p>Sinh ra khi ai-service TU CHOI (co than JSON, vi du 422 "chi 0/3 anh dat yeu cau")
 * — khac voi loi ket noi/timeout thuc su (van giu nguyen 503 qua {@link ApiException}).
 */
public class FaceEnrollRejectedException extends ApiException {

    private final List<FaceEnrollResult.Rejected> rejected;

    public FaceEnrollRejectedException(HttpStatus status, String message,
                                        List<FaceEnrollResult.Rejected> rejected) {
        super(status, message);
        this.rejected = rejected;
    }

    public List<FaceEnrollResult.Rejected> getRejected() {
        return rejected;
    }
}
