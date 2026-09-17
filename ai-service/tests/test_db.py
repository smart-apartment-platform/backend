import uuid

import pytest

import db


def test_luu_va_doc_lai_duoc_vector_512_chieu():
    vector = [0.0] * 512
    vector[0] = 1.0
    ma_cu_dan = uuid.uuid4()

    with db.get_conn() as conn:
        conn.execute(
            "INSERT INTO ai.face_embedding (id, resident_id, embedding, quality) "
            "VALUES (%s, %s, %s, %s)",
            (uuid.uuid4(), ma_cu_dan, db.as_vector(vector), 0.9),
        )
        conn.commit()
        doc_ra = conn.execute(
            "SELECT embedding FROM ai.face_embedding WHERE resident_id = %s",
            (ma_cu_dan,),
        ).fetchone()[0]

    assert len(doc_ra) == 512
    assert doc_ra[0] == 1.0


def test_toan_tu_cosine_chay_duoc():
    """Chot rang kieu vector va toan tu <=> that su dung duoc voi ai_user."""
    a = [1.0] + [0.0] * 511
    with db.get_conn() as conn:
        conn.execute(
            "INSERT INTO ai.face_embedding (id, resident_id, embedding, quality) "
            "VALUES (%s, %s, %s, %s)",
            (uuid.uuid4(), uuid.uuid4(), db.as_vector(a), 0.9),
        )
        conn.commit()
        khoang_cach = conn.execute(
            "SELECT embedding <=> %s FROM ai.face_embedding", (db.as_vector(a),)
        ).fetchone()[0]

    # Cosine distance cua mot vector voi chinh no la 0.
    assert khoang_cach == pytest.approx(0.0, abs=1e-6)
