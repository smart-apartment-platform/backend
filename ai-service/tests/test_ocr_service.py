import cv2
import numpy as np
import pytest

import ocr_service
from ocr_service import OcrService, normalize


def parser(lines: list[str], side: str = "front", boxes: list | None = None) -> dict:
    """Dùng parser thật nhưng không khởi tạo PaddleOCR/model nặng."""
    service = object.__new__(OcrService)
    return service._parse_text(lines, side=side, boxes=boxes)


def test_normalize_bo_dau_va_chu_d():
    assert normalize("Nơi thường trú: Đà Nẵng") == "NOI THUONG TRU: DA NANG"


def test_parse_mat_truoc_doc_du_cac_truong_co_nhan():
    data = parser([
        "Số CCCD: 012345678901",
        "HỌ VÀ TÊN: NGUYỄN VĂN A",
        "Ngày sinh: 01/02/1990",
        "Giới tính: Nam",
        "Quốc tịch: Việt Nam",
        "Quê quán: Hà Nội",
        "Nơi thường trú: 12 Đường ABC",
        "Có giá trị đến: 01-02-2030",
    ])

    assert data == {
        "id": "012345678901",
        "name": "NGUYỄN VĂN A",
        "dob": "01/02/1990",
        "sex": "NAM",
        "nationality": "Việt Nam",
        "hometown": "Hà Nội",
        "address": "12 Đường ABC",
        "issue_date": None,
        "doe": "01/02/2030",
    }


def test_parse_gioi_tinh_khi_ocr_tach_chu_va_khong_bat_nham_quoc_tich():
    data = parser([
        "Giới tính / Sex",
        "N am",
        "Quốc tịch: Việt Nam",
    ])

    assert data["sex"] == "NAM"

    only_nationality = parser(["Giới tính / Sex", "Quốc tịch: Việt Nam"])
    assert only_nationality["sex"] is None


def test_parse_mat_sau_khong_gan_ngay_cap_thanh_ngay_sinh():
    data = parser([
        "Số CCCD 012 345 678 901",
        "Ngày cấp",
        "10.10.2020",
        "Có giá trị đến",
        "10/10/2030",
    ], side="BACK")

    assert data["id"] == "012345678901"
    assert data["dob"] is None
    assert data["issue_date"] == "10/10/2020"
    assert data["doe"] == "10/10/2030"


def test_parse_nhan_bi_tach_dong_va_dia_chi_dung_lai_o_nhan_ke_tiep():
    data = parser([
        "HỌ VÀ TÊN",
        "TRẦN THỊ B",
        "NƠI THƯỜNG TRÚ",
        "12 Đường A",
        "Phường B",
        "QUÊ QUÁN",
        "Đà Nẵng",
        "NGÀY SINH",
        "03-04-1995",
        "CÓ GIÁ TRỊ ĐẾN",
        "03-04-2030",
    ])

    assert data["name"] == "TRẦN THỊ B"
    assert data["address"] == "12 Đường A, Phường B"
    assert data["hometown"] == "Đà Nẵng"
    assert data["dob"] == "03/04/1995"
    assert data["doe"] == "03/04/2030"


def test_parse_que_quan_bo_nhan_tieng_anh_bi_ocr_sai():
    data = parser([
        "Quê quán / Place of ongin, Dịch Vọng, Cầu Giấy, Hà Nội",
        "Nơi thường trú: 105 Xuân Thủy, Dịch Vọng, Cầu Giấy, Hà Nội",
    ])

    assert data["hometown"] == "Dịch Vọng, Cầu Giấy, Hà Nội"
    assert data["address"] == "105 Xuân Thủy, Dịch Vọng, Cầu Giấy, Hà Nội"


def test_parse_khong_co_du_lieu_co_y_nghia():
    data = parser(["ảnh bị mờ", "không đọc được"])

    assert all(value is None for value in data.values())


def test_extract_cccd_info_giai_ma_anh_va_doc_ket_qua_ocr():
    image = np.zeros((40, 40, 3), dtype=np.uint8)
    ok, encoded = cv2.imencode(".jpg", image)
    assert ok

    class FakeOcr:
        def ocr(self, _image, cls=True):
            assert cls is True
            box = [[0, 0], [10, 0], [10, 10], [0, 10]]
            return [[
                [box, ("Số CCCD: 012345678901", 0.99)],
                [box, ("HỌ VÀ TÊN: NGUYỄN VĂN A", 0.99)],
            ]]

    class FakeVietnameseReader:
        def refine_name(self, _image, lines, _boxes):
            return lines

        def refine_addresses(self, _image, lines, _boxes):
            return lines

    service = object.__new__(OcrService)
    service.ocr = FakeOcr()
    service.vietnamese_reader = FakeVietnameseReader()

    data = service.extract_cccd_info(encoded.tobytes())

    assert data["id"] == "012345678901"
    assert data["name"] == "NGUYỄN VĂN A"


def test_extract_local_re_doc_lai_que_quan_va_dia_chi_tieng_viet():
    image = np.zeros((120, 240, 3), dtype=np.uint8)
    ok, encoded = cv2.imencode(".jpg", image)
    assert ok

    box = [[0, 0], [200, 0], [200, 18], [0, 18]]

    class FakeOcr:
        def ocr(self, _image, cls=True):
            assert cls is True
            lines = [
                "Số CCCD: 012345678901",
                "Quê quán",
                "Dich Vong. Cau GiayHa Ni",
                "Nơi thường trú",
                "105Xuan Thy, Dich VongCau Giay. Ha Noi",
            ]
            return [[[box, (line, 0.99)] for line in lines]]

    class FakeVietnameseReader:
        def refine_name(self, _image, lines, _boxes):
            return lines

        def refine_addresses(self, _image, lines, _boxes):
            refined = list(lines)
            refined[2] = "Dịch Vọng, Cầu Giấy, Hà Nội"
            refined[4] = "105 Xuân Thủy, Dịch Vọng, Cầu Giấy, Hà Nội"
            return refined

    service = object.__new__(OcrService)
    service.ocr = FakeOcr()
    service.vietnamese_reader = FakeVietnameseReader()

    data = service.extract_cccd_info(encoded.tobytes())

    assert data["hometown"] == "Dịch Vọng, Cầu Giấy, Hà Nội"
    assert data["address"] == "105 Xuân Thủy, Dịch Vọng, Cầu Giấy, Hà Nội"


def test_extract_local_doc_lai_vung_gioi_tinh_khi_ocr_toan_anh_bo_sot():
    image = np.zeros((120, 240, 3), dtype=np.uint8)
    ok, encoded = cv2.imencode(".jpg", image)
    assert ok
    box = [[30, 35], [95, 35], [95, 48], [30, 48]]

    class FakeOcr:
        calls = 0

        def ocr(self, _image, cls=True):
            self.calls += 1
            lines = (["Giới tính / Sex", "Quốc tịch: Việt Nam"] if self.calls == 1
                     else ["Giới tính / Sex: Nam"])
            return [[[box, (line, .99)] for line in lines]]

    class FakeVietnameseReader:
        def refine_name(self, _image, lines, _boxes):
            return lines

        def refine_addresses(self, _image, lines, _boxes):
            return lines

    service = object.__new__(OcrService)
    service.ocr = FakeOcr()
    service.vietnamese_reader = FakeVietnameseReader()

    assert service.extract_cccd_info(encoded.tobytes())["sex"] == "NAM"
    assert service.ocr.calls == 2


def test_extract_cccd_info_anh_hong_tra_value_error():
    service = object.__new__(OcrService)
    with pytest.raises(ValueError, match="Invalid image data"):
        service.extract_cccd_info(b"not-an-image")


def test_fpt_ai_thanh_cong_duoc_chuyen_ve_contract_noi_bo(monkeypatch):
    class Response:
        status_code = 200

        def json(self):
            return {
                "errorCode": 0,
                "data": [{
                    "id": "012345678901",
                    "name": "NGUYEN VAN A",
                    "dob": "01/02/1990",
                    "sex": "Nam",
                    "nationality": "Viet Nam",
                    "home": "Ha Noi",
                    "address": "12 Duong A",
                    "issue_date": "01/02/2020",
                    "doe": "01/02/2030",
                }],
            }

    def post(url, headers, files, timeout):
        assert url.endswith("/vision/idr/vnm/")
        assert headers == {"api_key": "test-key"}
        assert files["image"][0] == "cccd.jpg"
        assert timeout == 3
        return Response()

    monkeypatch.setattr(ocr_service.httpx, "post", post)
    service = object.__new__(OcrService)
    service.fpt_api_key = "test-key"
    service.fpt_api_url = "https://api.fpt.ai/vision/idr/vnm/"
    service.fpt_timeout_seconds = 3

    assert service.extract_cccd_info(b"image-bytes") == {
        "id": "012345678901",
        "name": "NGUYEN VAN A",
        "dob": "01/02/1990",
        "sex": "Nam",
        "nationality": "Viet Nam",
        "hometown": "Ha Noi",
        "address": "12 Duong A",
        "issue_date": "01/02/2020",
        "doe": "01/02/2030",
    }


def test_fpt_ai_loi_http_chuyen_sang_paddleocr_local(monkeypatch):
    class Response:
        status_code = 503

        def json(self):
            return {}

    monkeypatch.setattr(ocr_service.httpx, "post", lambda *args, **kwargs: Response())
    service = object.__new__(OcrService)
    service.fpt_api_key = "test-key"
    service.fpt_api_url = "https://api.fpt.ai/vision/idr/vnm/"
    service.fpt_timeout_seconds = 3
    service._extract_local = lambda image_bytes, side: {
        "id": "local-id", "side": side,
    }

    assert service.extract_cccd_info(b"image-bytes", side="BACK") == {
        "id": "local-id", "side": "BACK",
    }


def test_fpt_thieu_gioi_tinh_thu_lai_local_nhung_giu_cac_truong_fpt(monkeypatch):
    service = object.__new__(OcrService)
    service.fpt_api_key = "test-key"
    service._extract_fpt = lambda _image: {"id": "012345678901", "name": "Tên từ FPT", "sex": None}
    service._extract_local = lambda _image, side: {"id": "wrong-id", "sex": "NAM"}

    assert service.extract_cccd_info(b"image-bytes") == {
        "id": "012345678901", "name": "Tên từ FPT", "sex": "NAM",
    }


def test_fpt_ai_payload_khong_phai_object_chuyen_sang_local(monkeypatch):
    class Response:
        status_code = 200

        def json(self):
            return ["unexpected-payload"]

    monkeypatch.setattr(ocr_service.httpx, "post", lambda *args, **kwargs: Response())
    service = object.__new__(OcrService)
    service.fpt_api_key = "test-key"
    service.fpt_api_url = "https://api.fpt.ai/vision/idr/vnm/"
    service.fpt_timeout_seconds = 3
    service._extract_local = lambda image_bytes, side: {"id": "local-id", "side": side}

    assert service.extract_cccd_info(b"image-bytes") == {
        "id": "local-id", "side": "front",
    }


def test_fpt_ethnicity_is_not_nationality_and_error_logs_do_not_leak_data(monkeypatch, caplog):
    class Response:
        status_code = 200

        def json(self):
            return {"errorCode": 0, "data": [{"ethnicity": "Kinh", "home": "N/A"}]}

    monkeypatch.setattr(ocr_service.httpx, "post", lambda *args, **kwargs: Response())
    service = object.__new__(OcrService)
    service.fpt_api_key = "test-key"
    service.fpt_api_url = "https://api.fpt.ai/vision/idr/vnm/"
    result = service._extract_fpt(b"test-image")
    assert result["nationality"] is None
    assert result["hometown"] is None

    Response.json = lambda self: {"errorCode": 1, "errorMessage": "PRIVATE-CCCD-NUMBER"}
    assert service._extract_fpt(b"test-image") is None
    assert "PRIVATE-CCCD-NUMBER" not in caplog.text
