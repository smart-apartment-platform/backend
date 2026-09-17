"""
Kho vector dac trung khuon mat.

Tim 1:N la MOT cau SQL: pgvector sap xep theo toan tu <=> (cosine distance) va
index HNSW lo phan con lai. Khong can dua vector ra khoi database.

Vector da chuan hoa L2 tu face_service, nen similarity = 1 - cosine_distance.
"""
import logging
import uuid

from dataclasses import dataclass

import db

logger = logging.getLogger(__name__)

# K > 1 KHONG can cho tinh dung: identify() gop theo nguoi roi lay diem cao nhat,
# nen nguoi thang LUON la chu cua dong co similarity cao nhat toan bang — ma dong
# do nam trong moi top-K voi K >= 1. Da kiem chung thuc nghiem: LIMIT 1, 5, 20,
# 100 va ca bang deu cho cung ket qua. 20 chi la bien du phong, khong phai nguong
# can thiet.
SO_HANG_LAY_VE = 20

# Duoi muc nay thi coi nhu khong khop ai. DAY KHONG PHAI NGUONG QUYET DINH —
# no chi cat nhieu: khong co no thi mot nguoi hoan toan la van bi gan cho cu dan
# "gan nhat" voi diem ~0, va endpoint khong bao gio tra ve resident_id = null.
# Ba nguong quyet dinh (0.40 / 0.55 / liveness 0.60) nam o access-service va deu
# cao hon han muc nay.
NGUONG_SAN = 0.20


@dataclass(frozen=True)
class Match:
    resident_id: str
    similarity: float


def save(resident_id: str, vectors: list[tuple[list[float], float]]) -> int:
    """Ghi de toan bo vector cua mot nguoi. Dang ky lai la THAY THE, khong tich luy —
    neu khong thi anh cu kem chat luong se keo tut do chinh xac mai mai."""
    with db.get_conn() as conn:
        conn.execute("DELETE FROM ai.face_embedding WHERE resident_id = %s", (resident_id,))
        # KHONG bat try/except quanh tung INSERT: mot vector loi phai lam nem loi ca
        # ham, de exception thoat khoi "with" nay va psycopg_pool tu rollback ca
        # DELETE lan cac INSERT da chay — vector cu con nguyen. Nuot loi tung dong
        # se pha vo tinh nguyen tu nay va lam mat vector cu ma khong co gi thay the.
        for embedding, quality in vectors:
            conn.execute(
                "INSERT INTO ai.face_embedding (id, resident_id, embedding, quality) "
                "VALUES (%s, %s, %s, %s)",
                (uuid.uuid4(), resident_id, db.as_vector(embedding), quality),
            )
        conn.commit()
    return len(vectors)


def delete(resident_id: str) -> int:
    with db.get_conn() as conn:
        con_tro = conn.execute(
            "DELETE FROM ai.face_embedding WHERE resident_id = %s", (resident_id,)
        )
        conn.commit()
        return con_tro.rowcount


def count(resident_id: str) -> tuple[int, str | None]:
    with db.get_conn() as conn:
        dong = conn.execute(
            "SELECT count(*), min(created_at) FROM ai.face_embedding WHERE resident_id = %s",
            (resident_id,),
        ).fetchone()
    so_luong = dong[0]
    return (so_luong, dong[1].isoformat() if so_luong else None)


def identify(embedding: list[float]) -> Match | None:
    """Tra ve nguoi giong nhat, hoac None neu chua ai dang ky.

    KHONG ap nguong o day — day la ham nhan dang thuan. Quyet dinh cho phep hay
    tu choi thuoc ve access-service."""
    with db.get_conn() as conn:
        dong = conn.execute(
            "SELECT resident_id, 1 - (embedding <=> %s) AS similarity "
            "FROM ai.face_embedding "
            "ORDER BY embedding <=> %s "
            "LIMIT %s",
            (db.as_vector(embedding), db.as_vector(embedding), SO_HANG_LAY_VE),
        ).fetchall()

    if not dong:
        return None

    # Gop theo nguoi, giu diem cao nhat. Lam o Python cho de doc: toi da 20 dong.
    tot_nhat: dict[str, float] = {}
    for resident_id, similarity in dong:
        khoa = str(resident_id)
        if similarity > tot_nhat.get(khoa, -1.0):
            tot_nhat[khoa] = similarity

    resident_id, similarity = max(tot_nhat.items(), key=lambda x: x[1])
    if similarity < NGUONG_SAN:
        return None
    return Match(resident_id=resident_id, similarity=float(similarity))
