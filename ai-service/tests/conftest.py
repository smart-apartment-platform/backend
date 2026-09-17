import os
from pathlib import Path

import pytest

# Cung quy uoc voi 4 service Java: doc env, mac dinh la DB dev cuc bo.
os.environ.setdefault("DB_URL", os.getenv("TEST_DB_URL", "postgresql://localhost:55432/srp"))
os.environ.setdefault("DB_USER", os.getenv("TEST_DB_USER", "ai_user"))
os.environ.setdefault("DB_PASSWORD", os.getenv("TEST_DB_PASSWORD", "ai_dev"))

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
