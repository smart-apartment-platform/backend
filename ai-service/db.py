"""
Ket noi Postgres cho ai-service.

ai-service la dich vu duy nhat cham vao schema `ai` — noi giu vector dac trung
khuon mat. ai_user co san `search_path = ai, public` (xem infra/postgres/init.sql),
`public` la de nhin thay kieu `vector` cua extension pgvector.
"""
import logging
import os
from contextlib import contextmanager
from pathlib import Path

import psycopg
from pgvector.psycopg import Vector, register_vector
from psycopg.conninfo import make_conninfo
from psycopg_pool import ConnectionPool

logger = logging.getLogger(__name__)

_pool: ConnectionPool | None = None


def _conninfo() -> str:
    url = os.getenv("DB_URL", "postgresql://localhost:55432/srp")
    user = os.getenv("DB_USER", "ai_user")
    password = os.getenv("DB_PASSWORD", "ai_dev")
    # Dung make_conninfo de escape dung cach cac ky tu dac biet trong password
    return make_conninfo(url, user=user, password=password)


def _sau_khi_ket_noi(conn: psycopg.Connection) -> None:
    # Phai dang ky tren TUNG ket noi, neu khong psycopg tra vector ve dang chuoi.
    register_vector(conn)


def get_pool() -> ConnectionPool:
    global _pool
    if _pool is None:
        _pool = ConnectionPool(
            _conninfo(),
            min_size=1,
            max_size=5,          # DB dev chi co max_connections=100, dung phan nho
            configure=_sau_khi_ket_noi,
            open=True,
        )
    return _pool


@contextmanager
def get_conn():
    with get_pool().connection() as conn:
        yield conn


def as_vector(gia_tri: list[float]) -> Vector:
    """Boc list[float] thanh kieu vector cua Postgres.

    register_vector() chi dang ky dumper cho numpy.ndarray va Vector, KHONG cho
    list thuan. Mot list gui thang se thanh `double precision[]`: cau INSERT van
    chay nho cast ngam theo kieu cot, nhung `embedding <=> %s` thi gay ngay voi
    loi "operator does not exist: vector <=> double precision[]".

    Nen MOI cho truyen vector lam tham so deu phai boc qua ham nay.
    """
    return Vector(gia_tri)


def apply_schema() -> None:
    """Chay schema.sql idempotent. ai-service khong dung Flyway (Python) —
    day la ngoai le co chu y so voi 4 service Java, xem spec muc 3.1."""
    sql = (Path(__file__).parent / "schema.sql").read_text(encoding="utf-8")
    with get_conn() as conn:
        conn.execute(sql)
        conn.commit()
    logger.info("Da ap dung schema cho ai.face_embedding")
