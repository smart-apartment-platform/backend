import hashlib
import http.client
import os
import urllib.request
from pathlib import Path

import pytest

# Cung quy uoc voi 4 service Java: doc env, mac dinh la DB dev cuc bo.
os.environ.setdefault("DB_URL", os.getenv("TEST_DB_URL", "postgresql://localhost:55432/srp"))
os.environ.setdefault("DB_USER", os.getenv("TEST_DB_USER", "ai_user"))
os.environ.setdefault("DB_PASSWORD", os.getenv("TEST_DB_PASSWORD", "ai_dev"))

# TestClient chay lifespan cua main.app o MOI test route. Shell cua dev co san
# FACE_PRELOAD=1 thi moi test route se nap model that — bo bien nay cho test kin.
os.environ.pop("FACE_PRELOAD", None)

# Model chong gia mao KHONG nam trong git (file nhi phan lon, xem models/README.md),
# ma FaceService() va AntiSpoof() deu bat buoc nap no. May vua clone ve se thieu file
# nay: test can model phai SKIP kem ly do, khong duoc vo thanh ERROR NO_SUCHFILE.
DUONG_DAN_MODEL = Path(__file__).parent.parent / "models" / "anti_spoof.onnx"
LY_DO_THIEU_MODEL = (
    "Thieu model models/anti_spoof.onnx — xem ai-service/models/README.md de tai"
)


def pytest_configure(config):
    config.addinivalue_line(
        "markers",
        "can_model: test nap model that (FaceService/AntiSpoof), tu skip khi thieu "
        "models/anti_spoof.onnx",
    )


def pytest_collection_modifyitems(config, items):
    # Gan marker skip luc thu thap test (khong phai trong than test): plugin skipping
    # danh gia marker nay TRUOC khi dung fixture, nen fixture scope=module nhu
    # `engine = FaceService()` khong bao gio bi goi tren may thieu model.
    if DUONG_DAN_MODEL.exists():
        return
    bo_qua = pytest.mark.skip(reason=LY_DO_THIEU_MODEL)
    for item in items:
        if item.get_closest_marker("can_model"):
            item.add_marker(bo_qua)


# Anh mau CHINH CHU cua kho model (yakhyo/face-anti-spoofing, Apache 2.0): mot mat that,
# mot anh gia. Tai luc test, KHONG commit. Ghim commit (khong dung nhanh main) va
# SHA-256 tung file, de kho thay doi hay bi sua cung khong am tham doi du lieu test.
# Nguon goc chi tiet: models/README.md.
KHO_ANH_MAU = "yakhyo/face-anti-spoofing"
COMMIT_ANH_MAU = "aea85c1fa14e4d52a7910af75d59ef51e62a2267"
SHA256_ANH_MAU = {
    "image_T1.jpg": "f4455149f488f76205fdee5499ec5261d08ef6279a1cff7b778ea85405331e94",  # that
    "image_F1.jpg": "4b11b5d7a8a8e4a88f5f16a5426a0a7692e39e5bb45bb03b4ebe5e1606336860",  # gia
}
THU_MUC_CACHE_ANH_MAU = Path(__file__).parent / ".cache_anh_mau"     # da gitignore


@pytest.fixture(scope="session")
def anh_mau_chinh_chu():
    """Tra ve ham lay(ten) -> bytes cua anh mau da kiem SHA-256.

    Dung lai ban trong cache neu dung hash; neu khong thi tai ve. Khong co mang hoac
    hash sai thi SKIP kem ly do — test KHONG BAO GIO fail vi mang."""

    def lay(ten: str) -> bytes:
        mong_doi = SHA256_ANH_MAU[ten]
        duong_dan = THU_MUC_CACHE_ANH_MAU / ten
        if duong_dan.exists():
            du_lieu = duong_dan.read_bytes()
            if hashlib.sha256(du_lieu).hexdigest() == mong_doi:
                return du_lieu
            # Ban cache sai hash (tai do dang, bi sua) -> bo qua, tai lai ben duoi.

        url = f"https://raw.githubusercontent.com/{KHO_ANH_MAU}/{COMMIT_ANH_MAU}/assets/{ten}"
        try:
            with urllib.request.urlopen(url, timeout=20) as phan_hoi:
                du_lieu = phan_hoi.read()
        except (OSError, http.client.HTTPException) as loi:   # URLError, timeout, SSL deu la OSError
            pytest.skip(f"Khong tai duoc anh mau {ten} tu {url} (khong co mang?): {loi}")

        thuc_te = hashlib.sha256(du_lieu).hexdigest()
        if thuc_te != mong_doi:
            pytest.skip(
                f"SHA-256 anh mau {ten} khong khop (mong doi {mong_doi}, nhan {thuc_te}) — "
                f"khong dung du lieu khong kiem chung duoc"
            )

        THU_MUC_CACHE_ANH_MAU.mkdir(exist_ok=True)
        tam = duong_dan.with_name(ten + ".dang_tai")
        tam.write_bytes(du_lieu)
        tam.replace(duong_dan)          # doi ten nguyen tu: khong de lai file cache do dang
        return du_lieu

    return lay


@pytest.fixture(scope="session", autouse=True)
def schema():
    import db
    db.apply_schema()


@pytest.fixture(autouse=True)
def sach_bang():
    """Moi test chay tren bang rong — khong de test nay lam hong test kia."""
    import db
    with db.get_conn() as conn:
        conn.execute("DELETE FROM ai.face_embedding")
        conn.commit()
    yield
