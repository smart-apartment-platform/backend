import os
import pytest

# Cung quy uoc voi 4 service Java: doc env, mac dinh la DB dev cuc bo.
os.environ.setdefault("DB_URL", os.getenv("TEST_DB_URL", "postgresql://localhost:55432/srp"))
os.environ.setdefault("DB_USER", os.getenv("TEST_DB_USER", "ai_user"))
os.environ.setdefault("DB_PASSWORD", os.getenv("TEST_DB_PASSWORD", "ai_dev"))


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
