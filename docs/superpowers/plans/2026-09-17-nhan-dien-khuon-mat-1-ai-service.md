# Nhận diện khuôn mặt — Kế hoạch 1/3: bộ máy nhận dạng trong ai-service

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `ai-service` tự đăng ký, xoá và nhận dạng 1:N khuôn mặt qua HTTP, với dữ liệu sinh trắc nằm trong schema `ai` và chống được ảnh in.

**Architecture:** `ai-service` sở hữu `ai.face_embedding` (pgvector 512 chiều). InsightFace `buffalo_l` phát hiện nhiều mặt mỗi khung hình và trích vector ArcFace đã chuẩn hoá L2; một model MiniFASNet riêng chấm điểm liveness. Tìm 1:N là một câu SQL dùng toán tử `<=>`. Service này là **hàm nhận dạng thuần — không ra quyết định cho phép/từ chối**; việc đó thuộc access-service ở kế hoạch 2.

**Tech Stack:** Python 3.11, FastAPI, ONNX Runtime (CPU), InsightFace, psycopg 3 + pgvector, pytest.

**Spec:** `docs/superpowers/specs/2026-09-17-nhan-dien-khuon-mat-design.md`

## Global Constraints

- Code và comment của `ai-service` viết **tiếng Việt không dấu**, đúng phong cách `ocr_service.py` đang có. Chuỗi trả về người dùng cuối nhìn thấy cũng không dấu.
- Vector **bắt buộc chuẩn hoá L2** trước khi lưu. Cả hệ thống dựa vào điều này: khi đó cosine similarity = tích vô hướng, và `similarity = 1 - (embedding <=> query)`.
- Chiều vector cố định **512**. Đổi model khác số chiều là đổi cả cột DB.
- **Không** chạy `CREATE EXTENSION vector` trong code: `ai_user` không phải superuser, extension đã do `srp_admin` tạo trong `infra/postgres/init.sql`.
- `ai_user` có `search_path = ai, public` — đặt sẵn để dùng được kiểu `vector`. Không đổi search_path.
- Model nạp **một lần lúc khởi động** vào biến toàn cục, đúng khuôn `ocr_service = OcrService()` trong `main.py`.
- Chạy **CPU**, không giả định có GPU.
- Test chạm DB đọc env `TEST_DB_URL` / `TEST_DB_USER` / `TEST_DB_PASSWORD`, mặc định `postgresql://localhost:55432/srp` + `ai_user` / `ai_dev` — cùng quy ước với 4 service Java.
- Lệnh test chạy từ thư mục `ai-service/`.

## Cấu trúc file

| File | Trách nhiệm |
|---|---|
| `ai-service/db.py` | Pool kết nối, đăng ký kiểu `vector`, chạy `schema.sql` lúc khởi động |
| `ai-service/schema.sql` | Tạo bảng + index, idempotent |
| `ai-service/face_service.py` | Nạp model, phát hiện mặt, trích vector, chấm liveness |
| `ai-service/face_repository.py` | Lưu / xoá / đếm / tìm 1:N trên pgvector |
| `ai-service/face_routes.py` | 4 endpoint HTTP, `APIRouter` |
| `ai-service/main.py` | Gắn router (giữ nguyên phần OCR) |
| `ai-service/tests/` | pytest |

`main.py` chỉ nhận thêm 3 dòng — route để ở file riêng để nó không phình ra khi phần khuôn mặt lớn dần.

---

### Task 1: Kết nối database và bảng `face_embedding`

**Files:**
- Create: `ai-service/db.py`
- Create: `ai-service/schema.sql`
- Create: `ai-service/tests/__init__.py` (rỗng)
- Create: `ai-service/tests/conftest.py`
- Create: `ai-service/tests/test_db.py`
- Modify: `ai-service/requirements.txt`
- Modify: `docker-compose.yml:162-167`

**Interfaces:**
- Consumes: không có (task đầu tiên)
- Produces: `db.get_conn()` — context manager trả `psycopg.Connection` đã đăng ký kiểu `vector`; `db.apply_schema() -> None`; `db.as_vector(gia_tri: list[float]) -> pgvector.psycopg.Vector` — **bắt buộc bọc mọi vector truyền làm tham số SQL**

- [ ] **Step 1: Thêm phụ thuộc**

Sửa `ai-service/requirements.txt`, thêm vào cuối:

```
psycopg[binary,pool]==3.2.3
pgvector==0.3.6
pytest==8.3.4
httpx==0.28.1
```

Cài: `cd ai-service && pip install -r requirements.txt`

- [ ] **Step 2: Viết `schema.sql`**

Tạo `ai-service/schema.sql`:

```sql
-- Bang vector dac trung khuon mat. Chay idempotent moi lan khoi dong.
--
-- KHONG co "CREATE EXTENSION vector" o day: ai_user khong phai superuser.
-- Extension da do srp_admin tao trong infra/postgres/init.sql.
CREATE TABLE IF NOT EXISTS ai.face_embedding (
    id          UUID PRIMARY KEY,
    resident_id UUID        NOT NULL,
    embedding   vector(512) NOT NULL,
    quality     REAL        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_face_embedding_resident
    ON ai.face_embedding (resident_id);

-- HNSW cho tim 1:N theo cosine. Vector da chuan hoa L2 nen cosine la dung phep do.
CREATE INDEX IF NOT EXISTS idx_face_embedding_vec
    ON ai.face_embedding USING hnsw (embedding vector_cosine_ops);
```

- [ ] **Step 3: Viết test thất bại**

Tạo `ai-service/tests/conftest.py`:

```python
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
```

Tạo `ai-service/tests/test_db.py`:

```python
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
```

- [ ] **Step 4: Chạy test để xác nhận nó hỏng**

Chạy: `cd ai-service && pytest tests/test_db.py -v`
Kết quả mong đợi: FAIL với `ModuleNotFoundError: No module named 'db'`

- [ ] **Step 5: Viết `db.py`**

Tạo `ai-service/db.py`:

```python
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
from psycopg_pool import ConnectionPool

logger = logging.getLogger(__name__)

_pool: ConnectionPool | None = None


def _conninfo() -> str:
    url = os.getenv("DB_URL", "postgresql://localhost:55432/srp")
    user = os.getenv("DB_USER", "ai_user")
    password = os.getenv("DB_PASSWORD", "ai_dev")
    return f"{url}?user={user}&password={password}"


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
```

- [ ] **Step 6: Chạy test để xác nhận nó pass**

Chạy: `cd ai-service && pytest tests/test_db.py -v`
Kết quả mong đợi: PASS cả 2 test

- [ ] **Step 7: Cấp biến môi trường DB cho container**

Sửa `docker-compose.yml`, khối `ai-service:` (dòng 162), thành:

```yaml
  ai-service:
    build:
      context: ./ai-service
      dockerfile: Dockerfile
    container_name: srp-ai-service
    environment:
      DB_URL: postgresql://postgres:5432/srp
      DB_USER: ai_user
      DB_PASSWORD: ai_dev          # DEV ONLY
    depends_on:
      postgres:
        condition: service_healthy
    networks: [srp-net]
```

- [ ] **Step 8: Commit**

```bash
git add ai-service/db.py ai-service/schema.sql ai-service/requirements.txt \
        ai-service/tests/ docker-compose.yml
git commit -m "feat:[AI] Ket noi Postgres va bang face_embedding (pgvector 512 chieu)"
```

---

### Task 2: Phát hiện nhiều mặt và trích vector

**Files:**
- Create: `ai-service/face_service.py`
- Create: `ai-service/tests/test_face_service.py`
- Create: `ai-service/tests/fixtures/README.md`
- Modify: `ai-service/requirements.txt`
- Modify: `ai-service/Dockerfile:26`

**Interfaces:**
- Consumes: không có
- Produces:
  - `face_service.DetectedFace` — dataclass đông cứng: `bbox: tuple[int,int,int,int]`, `embedding: list[float]` (512, chuẩn hoá L2), `quality: float`, `liveness: float` (Task 2 luôn đặt `liveness=1.0`, Task 3 điền thật)
  - `face_service.FaceService.detect(image_bytes: bytes) -> list[DetectedFace]`
  - `face_service.FaceService()` — nạp model, tốn vài giây, chỉ tạo một lần

- [ ] **Step 1: Thêm phụ thuộc**

Thêm vào cuối `ai-service/requirements.txt`:

```
insightface==0.7.3
onnxruntime==1.20.1
```

Cài: `cd ai-service && pip install -r requirements.txt`

- [ ] **Step 2: Chuẩn bị ảnh mẫu**

Tạo `ai-service/tests/fixtures/README.md`:

```markdown
# Ảnh mẫu cho test nhận diện khuôn mặt

Không commit ảnh người thật lên repo. Tự chụp và đặt vào đây trước khi chạy test:

| Tên file | Nội dung |
|---|---|
| `nguoi_a_1.jpg` | Người A, chụp chính diện, đủ sáng |
| `nguoi_a_2.jpg` | Người A, góc khác hoặc lần chụp khác |
| `nguoi_b_1.jpg` | Người B — một người KHÁC |
| `hai_mat.jpg`   | Hai người trong cùng một khung hình |
| `anh_in_a.jpg`  | Chụp lại một tấm ảnh in hoặc màn hình điện thoại đang hiện ảnh người A |

Thiếu file nào thì test tương ứng tự bỏ qua (skip) kèm lý do, không làm hỏng cả bộ.
```

Thêm vào `ai-service/.gitignore`:

```
tests/fixtures/*.jpg
```

- [ ] **Step 3: Viết test thất bại**

Tạo `ai-service/tests/test_face_service.py`:

```python
import math
from pathlib import Path

import pytest

from face_service import FaceService

FIXTURES = Path(__file__).parent / "fixtures"


def anh(ten: str) -> bytes:
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return duong_dan.read_bytes()


@pytest.fixture(scope="module")
def engine() -> FaceService:
    return FaceService()


def test_anh_mot_nguoi_tra_ve_dung_mot_khuon_mat(engine):
    ket_qua = engine.detect(anh("nguoi_a_1.jpg"))
    assert len(ket_qua) == 1


def test_vector_co_512_chieu_va_da_chuan_hoa(engine):
    mat = engine.detect(anh("nguoi_a_1.jpg"))[0]

    assert len(mat.embedding) == 512
    do_dai = math.sqrt(sum(x * x for x in mat.embedding))
    assert do_dai == pytest.approx(1.0, abs=1e-4)


def test_anh_hai_nguoi_tra_ve_hai_khuon_mat(engine):
    """Day la ca 'quet mot luc nhieu mat' — phai ra danh sach, khong phai mot ket qua."""
    ket_qua = engine.detect(anh("hai_mat.jpg"))
    assert len(ket_qua) == 2


def test_anh_khong_co_mat_tra_ve_danh_sach_rong(engine):
    # Anh den 100x100, khong co khuon mat nao.
    import cv2
    import numpy as np

    den = np.zeros((100, 100, 3), dtype=np.uint8)
    ok, buf = cv2.imencode(".jpg", den)
    assert ok
    assert engine.detect(buf.tobytes()) == []


def test_cung_mot_nguoi_thi_giong_nhau_hon_hai_nguoi_khac(engine):
    a1 = engine.detect(anh("nguoi_a_1.jpg"))[0].embedding
    a2 = engine.detect(anh("nguoi_a_2.jpg"))[0].embedding
    b1 = engine.detect(anh("nguoi_b_1.jpg"))[0].embedding

    def giong(x, y):
        return sum(p * q for p, q in zip(x, y))   # vector da chuan hoa -> tich vo huong

    assert giong(a1, a2) > giong(a1, b1)
    assert giong(a1, a2) > 0.4
```

- [ ] **Step 4: Chạy test để xác nhận nó hỏng**

Chạy: `cd ai-service && pytest tests/test_face_service.py -v`
Kết quả mong đợi: FAIL với `ModuleNotFoundError: No module named 'face_service'`

- [ ] **Step 5: Viết `face_service.py`**

Tạo `ai-service/face_service.py`:

```python
"""
Phat hien khuon mat va trich vector dac trung.

Dung InsightFace buffalo_l: SCRFD phat hien mat, ArcFace w600k_r50 tra vector 512
chieu. Goi mot lan tren mot khung hinh se tra ve MOI khuon mat thay duoc — do la
cach "quet mot luc nhieu mat" hoat dong, khong phai ghep them gi.

Nap model mot lan vao bien toan cuc luc khoi dong, cung khuon voi OcrService.
"""
import logging
from dataclasses import dataclass

import cv2
import numpy as np
from insightface.app import FaceAnalysis

logger = logging.getLogger(__name__)

CHIEU_VECTOR = 512

# Mat nho hon nguong nay thi anh qua xa hoac qua mo de nhan dang tin cay.
CANH_MAT_TOI_THIEU = 60


@dataclass(frozen=True)
class DetectedFace:
    bbox: tuple[int, int, int, int]      # x, y, rong, cao
    embedding: list[float]               # 512 chieu, DA chuan hoa L2
    quality: float                       # 0..1
    liveness: float                      # 0..1 — Task 3 dien that, truoc do luon 1.0


class FaceService:
    def __init__(self) -> None:
        # ctx_id=-1 nghia la CPU. det_size co dinh de ket qua on dinh giua cac lan chay.
        self._app = FaceAnalysis(name="buffalo_l", providers=["CPUExecutionProvider"])
        self._app.prepare(ctx_id=-1, det_size=(640, 640))
        logger.info("Da nap model nhan dien khuon mat buffalo_l")

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        anh = cv2.imdecode(np.frombuffer(image_bytes, np.uint8), cv2.IMREAD_COLOR)
        if anh is None:
            raise ValueError("Khong doc duoc anh")

        ket_qua: list[DetectedFace] = []
        for mat in self._app.get(anh):
            x1, y1, x2, y2 = (int(v) for v in mat.bbox)
            rong, cao = x2 - x1, y2 - y1
            if min(rong, cao) < CANH_MAT_TOI_THIEU:
                continue

            vector = np.asarray(mat.normed_embedding, dtype=np.float32)
            # InsightFace da chuan hoa san, nhung chot lai o day vi CA HE THONG
            # dua vao dieu nay: cosine similarity = tich vo huong.
            do_dai = float(np.linalg.norm(vector))
            if do_dai > 0:
                vector = vector / do_dai

            ket_qua.append(DetectedFace(
                bbox=(x1, y1, rong, cao),
                embedding=[float(v) for v in vector],
                quality=self._cham_chat_luong(mat, rong, cao),
                liveness=1.0,
            ))
        return ket_qua

    @staticmethod
    def _cham_chat_luong(mat, rong: int, cao: int) -> float:
        """Diem chat luong tho: do tin cay phat hien nhan voi do lon khuon mat.

        Dung de TU CHOI anh dang ky kem, khong dung de quyet dinh ra vao."""
        tin_cay = float(getattr(mat, "det_score", 1.0))
        do_lon = min(1.0, min(rong, cao) / 160.0)
        return round(tin_cay * do_lon, 4)
```

- [ ] **Step 6: Chạy test để xác nhận nó pass**

Chạy: `cd ai-service && pytest tests/test_face_service.py -v`
Kết quả mong đợi: PASS. Lần chạy đầu tải model `buffalo_l` (~280 MB) về `~/.insightface`, mất vài phút. Nếu chưa đặt ảnh mẫu thì các test cần ảnh sẽ SKIP kèm lý do, chỉ `test_anh_khong_co_mat_tra_ve_danh_sach_rong` chạy thật.

- [ ] **Step 7: Nướng model vào image**

Sửa `ai-service/Dockerfile`, thay dòng `COPY main.py ocr_service.py vietnamese_reader.py ./` thành:

```dockerfile
# Tai san model truoc, de container khoi dong khong phai cho tai ~280 MB.
RUN python -c "from insightface.app import FaceAnalysis; \
    a = FaceAnalysis(name='buffalo_l', providers=['CPUExecutionProvider']); \
    a.prepare(ctx_id=-1, det_size=(640, 640))"

COPY main.py ocr_service.py vietnamese_reader.py ./
COPY db.py schema.sql face_service.py ./
```

- [ ] **Step 8: Commit**

```bash
git add ai-service/face_service.py ai-service/requirements.txt ai-service/Dockerfile \
        ai-service/tests/ ai-service/.gitignore
git commit -m "feat:[AI] Phat hien nhieu mat moi khung hinh va trich vector ArcFace 512 chieu"
```

---

### Task 3: Chấm điểm liveness để chặn ảnh in

**Files:**
- Modify: `ai-service/face_service.py`
- Create: `ai-service/anti_spoof.py`
- Create: `ai-service/tests/test_anti_spoof.py`
- Modify: `ai-service/Dockerfile`

**Interfaces:**
- Consumes: `face_service.DetectedFace`
- Produces: `anti_spoof.AntiSpoof.score(anh_bgr: np.ndarray, bbox: tuple[int,int,int,int]) -> float` — trả 0..1, càng cao càng có khả năng là mặt thật

> **Rủi ro đã biết:** đây là task duy nhất trong kế hoạch có phụ thuộc bên ngoài chưa chốt được nguồn. MiniFASNet không có gói pip chính thức. Step 1 là bước **xác minh có điều kiện dừng rõ ràng** — nếu không lấy được model thì dừng, báo lại, và áp phương án dự phòng đã ghi trong spec (bỏ chống giả, ghi vào phần hạn chế). Không tự chế heuristic thay thế: một bộ chống giả tự nghĩ ra mà không đo được thì tệ hơn là không có, vì nó tạo cảm giác an toàn giả.

- [ ] **Step 1: Chốt nguồn model chống giả**

Tìm bản ONNX của MiniFASNet (Silent-Face-Anti-Spoofing, mô hình `2.7_80x80_MiniFASNetV2`). Đặt file vào `ai-service/models/anti_spoof.onnx`.

Tiêu chí nghiệm thu trước khi đi tiếp:

```bash
cd ai-service && python -c "
import onnxruntime as ort
s = ort.InferenceSession('models/anti_spoof.onnx', providers=['CPUExecutionProvider'])
print('input :', [(i.name, i.shape) for i in s.get_inputs()])
print('output:', [(o.name, o.shape) for o in s.get_outputs()])
"
```

Mong đợi: một input dạng `[1, 3, 80, 80]`, một output dạng `[1, 3]` (3 lớp: giả-dạng-1, thật, giả-dạng-2).

**Nếu không lấy được model:** dừng task này, báo lại cho người ra quyết định, chuyển sang Task 4. Spec mục 10 đã ghi sẵn phương án bỏ chống giả như một hạn chế được tuyên bố.

- [ ] **Step 2: Viết test thất bại**

Tạo `ai-service/tests/test_anti_spoof.py`:

```python
from pathlib import Path

import cv2
import numpy as np
import pytest

from anti_spoof import AntiSpoof
from face_service import FaceService

FIXTURES = Path(__file__).parent / "fixtures"


def anh_bgr(ten: str):
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return cv2.imread(str(duong_dan))


@pytest.fixture(scope="module")
def cham():
    return AntiSpoof()


@pytest.fixture(scope="module")
def engine():
    return FaceService()


def diem(cham, engine, ten: str) -> float:
    goc = anh_bgr(ten)
    ok, buf = cv2.imencode(".jpg", goc)
    assert ok
    mat = engine.detect(buf.tobytes())
    assert mat, f"Khong tim thay khuon mat nao trong {ten}"
    return cham.score(goc, mat[0].bbox)


def test_mat_that_duoc_diem_cao(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > 0.6


def test_anh_in_bi_diem_thap(cham, engine):
    """Day dung la kieu tan cong hoi dong hay thu tai cho: gio anh dien thoai len."""
    assert diem(cham, engine, "anh_in_a.jpg") < 0.6


def test_mat_that_luon_cao_hon_anh_in(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > diem(cham, engine, "anh_in_a.jpg")
```

- [ ] **Step 3: Chạy test để xác nhận nó hỏng**

Chạy: `cd ai-service && pytest tests/test_anti_spoof.py -v`
Kết quả mong đợi: FAIL với `ModuleNotFoundError: No module named 'anti_spoof'`

- [ ] **Step 4: Viết `anti_spoof.py`**

Tạo `ai-service/anti_spoof.py`:

```python
"""
Cham diem lieu khuon mat truoc camera la nguoi that hay mot tam anh phang.

Dung MiniFASNet (Silent-Face-Anti-Spoofing) chay ONNX tren CPU. Thu dong: khong
bat nguoi dung nhay mat hay quay dau, nen van quet lien tuc duoc.

GIOI HAN: chi chan duoc ANH PHANG (anh in, man hinh dien thoai). Mat na 3D hay
deepfake thoi gian thuc deu vuot qua duoc — xem spec muc 10.
"""
import logging
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort

logger = logging.getLogger(__name__)

CANH_VAO = 80

# MiniFASNet can vung anh RONG HON khuon mat: ket cau vien, bong do va van moire
# cua man hinh nam o ria chu khong nam tren mat. Cat sat mat la vut di tin hieu.
HE_SO_NOI_RONG = 2.7


class AntiSpoof:
    def __init__(self, duong_dan_model: str | None = None) -> None:
        mac_dinh = Path(__file__).parent / "models" / "anti_spoof.onnx"
        duong_dan = Path(duong_dan_model) if duong_dan_model else mac_dinh
        self._session = ort.InferenceSession(
            str(duong_dan), providers=["CPUExecutionProvider"]
        )
        self._ten_input = self._session.get_inputs()[0].name
        logger.info("Da nap model chong gia mao tu %s", duong_dan)

    def score(self, anh_bgr: np.ndarray, bbox: tuple[int, int, int, int]) -> float:
        vung = self._cat_vung_noi_rong(anh_bgr, bbox)
        vung = cv2.resize(vung, (CANH_VAO, CANH_VAO))

        dau_vao = vung.transpose(2, 0, 1).astype(np.float32)[np.newaxis, ...]
        dau_ra = self._session.run(None, {self._ten_input: dau_vao})[0][0]

        xac_suat = self._softmax(dau_ra)
        # Lop 1 la "mat that"; lop 0 va 2 la hai kieu gia mao.
        return float(xac_suat[1])

    @staticmethod
    def _cat_vung_noi_rong(anh: np.ndarray, bbox: tuple[int, int, int, int]) -> np.ndarray:
        x, y, rong, cao = bbox
        tam_x, tam_y = x + rong / 2, y + cao / 2
        canh = max(rong, cao) * HE_SO_NOI_RONG

        cao_anh, rong_anh = anh.shape[:2]
        trai = max(0, int(tam_x - canh / 2))
        tren = max(0, int(tam_y - canh / 2))
        phai = min(rong_anh, int(tam_x + canh / 2))
        duoi = min(cao_anh, int(tam_y + canh / 2))
        return anh[tren:duoi, trai:phai]

    @staticmethod
    def _softmax(x: np.ndarray) -> np.ndarray:
        e = np.exp(x - np.max(x))
        return e / e.sum()
```

- [ ] **Step 5: Chạy test để xác nhận nó pass**

Chạy: `cd ai-service && pytest tests/test_anti_spoof.py -v`
Kết quả mong đợi: PASS cả 3 test (hoặc SKIP nếu chưa có ảnh mẫu)

- [ ] **Step 6: Nối liveness vào `detect`**

Sửa `ai-service/face_service.py`. Thêm vào khối import ở đầu file:

```python
from anti_spoof import AntiSpoof
```

Trong `__init__`, thêm sau dòng `logger.info(...)`:

```python
        self._chong_gia = AntiSpoof()
```

Trong `detect`, thay `liveness=1.0,` bằng:

```python
                liveness=self._chong_gia.score(anh, (x1, y1, rong, cao)),
```

- [ ] **Step 7: Chạy lại toàn bộ test**

Chạy: `cd ai-service && pytest tests/ -v`
Kết quả mong đợi: tất cả PASS. `test_vector_co_512_chieu_va_da_chuan_hoa` vẫn pass vì liveness không đụng tới vector.

- [ ] **Step 8: Đưa model vào image**

Sửa `ai-service/Dockerfile`, thêm vào cuối khối `COPY`:

```dockerfile
COPY anti_spoof.py ./
COPY models/ ./models/
```

- [ ] **Step 9: Commit**

```bash
git add ai-service/anti_spoof.py ai-service/face_service.py ai-service/models/ \
        ai-service/Dockerfile ai-service/tests/test_anti_spoof.py
git commit -m "feat:[AI] Chong gia mao anh phang bang MiniFASNet chay ONNX"
```

---

### Task 4: Lưu, xoá và tìm 1:N trên pgvector

**Files:**
- Create: `ai-service/face_repository.py`
- Create: `ai-service/tests/test_face_repository.py`

**Interfaces:**
- Consumes: `db.get_conn()`
- Produces:
  - `face_repository.Match` — dataclass đông cứng: `resident_id: str`, `similarity: float`
  - `face_repository.save(resident_id: str, vectors: list[tuple[list[float], float]]) -> int` — mỗi phần tử là `(embedding, quality)`; **xoá hết vector cũ của người đó trước khi ghi**
  - `face_repository.delete(resident_id: str) -> int`
  - `face_repository.count(resident_id: str) -> tuple[int, str | None]` — `(so_luong, thoi_diem_dang_ky_iso)`
  - `face_repository.identify(embedding: list[float]) -> Match | None` — trả `None` khi chưa ai đăng ký **hoặc** khi điểm giống nhất dưới `NGUONG_SAN`
  - `face_repository.NGUONG_SAN = 0.20`

> **Ngưỡng sàn không phải ngưỡng quyết định.** `NGUONG_SAN = 0.20` chỉ để cắt nhiễu: không có nó thì một người hoàn toàn lạ vẫn được gán cho cư dân "gần nhất" với điểm 0.02, và endpoint sẽ không bao giờ trả về `resident_id: null` như spec mục 7.1 yêu cầu. Ba ngưỡng quyết định (0.40 / 0.55 / liveness 0.60) vẫn nằm ở access-service và đều cao hơn hẳn mức sàn này, nên sàn không ảnh hưởng tới chính sách.

- [ ] **Step 1: Viết test thất bại**

Tạo `ai-service/tests/test_face_repository.py`:

```python
import uuid

import pytest

import face_repository as kho


def vector(chieu_chinh: int, do_lech: float = 0.0) -> list[float]:
    """Vector don vi tren mot truc, lech nhe de tao cac muc do giong nhau khac nhau."""
    v = [0.0] * 512
    v[chieu_chinh] = 1.0
    if do_lech:
        v[(chieu_chinh + 1) % 512] = do_lech
    do_dai = sum(x * x for x in v) ** 0.5
    return [x / do_dai for x in v]


def test_luu_nhieu_vector_cho_mot_nguoi():
    ma = str(uuid.uuid4())
    assert kho.save(ma, [(vector(0), 0.9), (vector(0, 0.1), 0.8)]) == 2
    assert kho.count(ma)[0] == 2


def test_dang_ky_lai_thay_the_toan_bo_khong_tich_luy():
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(0, 0.1), 0.8)])
    kho.save(ma, [(vector(5), 0.95)])

    assert kho.count(ma)[0] == 1


def test_tim_ra_dung_nguoi_da_dang_ky():
    ma_a, ma_b = str(uuid.uuid4()), str(uuid.uuid4())
    kho.save(ma_a, [(vector(0), 0.9)])
    kho.save(ma_b, [(vector(100), 0.9)])

    khop = kho.identify(vector(0, 0.05))

    assert khop is not None
    assert khop.resident_id == ma_a
    assert khop.similarity > 0.9


def test_bang_rong_thi_tra_ve_none():
    assert kho.identify(vector(0)) is None


def test_nguoi_hoan_toan_la_thi_tra_ve_none_chu_khong_gan_bua():
    """Khong co nguong san thi nguoi la van bi gan cho cu dan 'gan nhat' voi diem
    ~0, va endpoint se khong bao gio tra ve resident_id null nhu spec muc 7.1."""
    kho.save(str(uuid.uuid4()), [(vector(0), 0.9)])

    assert kho.identify(vector(300)) is None      # truc vuong goc -> similarity ~ 0


def test_xoa_thi_khong_tim_thay_nua():
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])

    assert kho.delete(ma) == 1
    assert kho.identify(vector(0)) is None
    assert kho.count(ma) == (0, None)


def test_gop_theo_nguoi_lay_diem_cao_nhat():
    """Mot nguoi co nhieu vector — ket qua phai la MOT dong voi diem tot nhat."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(50), 0.9)])

    khop = kho.identify(vector(50))

    assert khop.resident_id == ma
    assert khop.similarity == pytest.approx(1.0, abs=1e-4)
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Chạy: `cd ai-service && pytest tests/test_face_repository.py -v`
Kết quả mong đợi: FAIL với `ModuleNotFoundError: No module named 'face_repository'`

- [ ] **Step 3: Viết `face_repository.py`**

Tạo `ai-service/face_repository.py`:

```python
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
# nen nguoi thang luon la chu cua dong gan nhat TOAN BANG — ma dong do nam trong
# moi top-K voi K >= 1. Giu 20 lam bien du phong, khong phai de "chong che mat nhau".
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
```

- [ ] **Step 4: Chạy test để xác nhận nó pass**

Chạy: `cd ai-service && pytest tests/test_face_repository.py -v`
Kết quả mong đợi: PASS cả 7 test

- [ ] **Step 5: Commit**

```bash
git add ai-service/face_repository.py ai-service/tests/test_face_repository.py
git commit -m "feat:[AI] Kho vector khuon mat: luu, xoa va tim 1:N bang pgvector"
```

---

### Task 5: Bốn endpoint HTTP

**Files:**
- Create: `ai-service/face_routes.py`
- Create: `ai-service/tests/test_face_routes.py`
- Modify: `ai-service/main.py`
- Modify: `ai-service/Dockerfile`

**Interfaces:**
- Consumes: `face_service.FaceService.detect`, `face_repository.save/delete/count/identify`
- Produces: `face_routes.router` — `APIRouter` với 4 đường dẫn; `face_routes.get_engine()` — trả instance dùng chung, ghi đè được trong test bằng `app.dependency_overrides`

- [ ] **Step 1: Viết test thất bại**

Tạo `ai-service/tests/test_face_routes.py`:

```python
import io
import uuid

import pytest
from fastapi.testclient import TestClient

import face_repository as kho
from face_service import DetectedFace


class EngineGia:
    """Thay model that trong test route: model that cham va can anh mau.

    Test o day kiem HOP DONG HTTP — hinh dang JSON, ma loi, ket noi cac manh —
    chu khong kiem chat luong nhan dang. Chat luong nhan dang da co test rieng
    o test_face_service.py va test_anti_spoof.py."""

    def __init__(self, ket_qua: list[DetectedFace]):
        self.ket_qua = ket_qua

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        return self.ket_qua


def vector(chieu: int) -> list[float]:
    v = [0.0] * 512
    v[chieu] = 1.0
    return v


def mat(chieu: int, liveness: float = 0.95, quality: float = 0.9) -> DetectedFace:
    return DetectedFace(bbox=(10, 20, 100, 100), embedding=vector(chieu),
                        quality=quality, liveness=liveness)


class Ban:
    """Gop client va cach thay engine vao mot cho, de test khong phai gan
    thuoc tinh tuy tien len doi tuong app."""

    def __init__(self, client: TestClient, app):
        self._client = client
        self._app = app

    def dat_engine(self, ket_qua: list[DetectedFace]) -> None:
        import face_routes
        self._app.dependency_overrides[face_routes.get_engine] = lambda: EngineGia(ket_qua)

    def __getattr__(self, ten):
        return getattr(self._client, ten)      # post / get / delete chuyen thang cho client


@pytest.fixture
def client():
    from main import app

    with TestClient(app) as c:
        yield Ban(c, app)
    app.dependency_overrides.clear()


def anh_gia(ten: str = "a.jpg"):
    return (ten, io.BytesIO(b"khong-phai-anh-that"), "image/jpeg")


def test_enroll_luu_du_so_anh(client):
    ma = str(uuid.uuid4())
    client.dat_engine([mat(0)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", anh_gia("2.jpg")),
                           ("images", anh_gia("3.jpg"))])

    assert r.status_code == 200
    assert r.json()["enrolled"] == 3
    assert kho.count(ma)[0] == 3


def test_enroll_tu_choi_anh_khong_thay_mat(client):
    ma = str(uuid.uuid4())
    client.dat_engine([])            # khong phat hien mat nao

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia())])

    assert r.status_code == 422
    assert "khong thay mat" in r.json()["detail"].lower()


def test_enroll_tu_choi_anh_co_nhieu_mat(client):
    ma = str(uuid.uuid4())
    client.dat_engine([mat(0), mat(1)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia())])

    assert r.status_code == 422
    assert "nhieu mat" in r.json()["detail"].lower()


def test_identify_tra_ve_moi_khuon_mat_trong_khung(client):
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])
    client.dat_engine([mat(0), mat(300)])     # mot nguoi quen, mot nguoi la

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    assert r.status_code == 200
    faces = r.json()["faces"]
    assert len(faces) == 2
    assert faces[0]["resident_id"] == ma
    assert faces[0]["similarity"] == pytest.approx(1.0, abs=1e-4)
    assert faces[1]["resident_id"] is None
    assert faces[0]["bbox"] == [10, 20, 100, 100]


def test_identify_khung_khong_co_mat_tra_danh_sach_rong(client):
    client.dat_engine([])
    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    assert r.status_code == 200
    assert r.json()["faces"] == []


def test_identify_van_tra_liveness_de_ben_goi_tu_quyet(client):
    """ai-service KHONG tu choi vi liveness thap — no chi bao diem."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])
    client.dat_engine([mat(0, liveness=0.1)])

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    faces = r.json()["faces"]
    assert faces[0]["liveness"] == pytest.approx(0.1)
    assert faces[0]["resident_id"] == ma       # van nhan dang, khong tu chan


def test_delete_xoa_het_va_get_bao_so_khong(client):
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(1), 0.9)])

    r = client.delete(f"/api/v1/ai/face/{ma}")
    assert r.status_code == 200
    assert r.json()["deleted"] == 2

    r = client.get(f"/api/v1/ai/face/{ma}")
    assert r.json() == {"count": 0, "enrolled_at": None}
```

- [ ] **Step 2: Chạy test để xác nhận nó hỏng**

Chạy: `cd ai-service && pytest tests/test_face_routes.py -v`
Kết quả mong đợi: FAIL với `ModuleNotFoundError: No module named 'face_routes'`

- [ ] **Step 3: Viết `face_routes.py`**

Tạo `ai-service/face_routes.py`:

```python
"""
Endpoint nhan dien khuon mat.

Dich vu nay la HAM NHAN DANG THUAN: no bao "day la ai, giong bao nhieu, co ve that
khong" va dung o do. Quyet dinh cho vao hay chan thuoc ve access-service — de o day
thi kiosk se tro thanh noi quyet dinh, ma kiosk thi khong tin duoc.
"""
import logging

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile

import face_repository as kho
from face_service import FaceService

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api/v1/ai/face")

SO_ANH_TOI_THIEU = 3
SO_ANH_TOI_DA = 5

_engine: FaceService | None = None


def get_engine() -> FaceService:
    """Nap model mot lan, lan dau co nguoi goi toi. Test ghi de bang
    app.dependency_overrides de khong phai nap model that."""
    global _engine
    if _engine is None:
        _engine = FaceService()
    return _engine


@router.post("/enroll")
async def enroll(resident_id: str = Form(...),
                 images: list[UploadFile] = File(...),
                 engine: FaceService = Depends(get_engine)):
    if not SO_ANH_TOI_THIEU <= len(images) <= SO_ANH_TOI_DA:
        raise HTTPException(
            422, f"Can tu {SO_ANH_TOI_THIEU} den {SO_ANH_TOI_DA} anh, nhan duoc {len(images)}")

    vectors: list[tuple[list[float], float]] = []
    for thu_tu, anh in enumerate(images):
        mat = engine.detect(await anh.read())
        if not mat:
            raise HTTPException(422, f"Anh thu {thu_tu + 1}: khong thay mat nguoi trong anh")
        if len(mat) > 1:
            raise HTTPException(
                422, f"Anh thu {thu_tu + 1}: thay nhieu mat trong anh, can anh chi mot nguoi")
        vectors.append((mat[0].embedding, mat[0].quality))

    so_luong = kho.save(resident_id, vectors)
    diem_tb = round(sum(q for _, q in vectors) / len(vectors), 4)
    logger.info("Da dang ky %d anh cho cu dan %s", so_luong, resident_id)
    return {"enrolled": so_luong, "quality_avg": diem_tb}


@router.post("/identify")
async def identify(image: UploadFile = File(...),
                   engine: FaceService = Depends(get_engine)):
    """Tra ve MOI khuon mat trong khung hinh, ke ca nhung mat khong khop ai."""
    faces = []
    for mat in engine.detect(await image.read()):
        khop = kho.identify(mat.embedding)
        faces.append({
            "bbox": list(mat.bbox),
            "resident_id": khop.resident_id if khop else None,
            "similarity": round(khop.similarity, 4) if khop else 0.0,
            "liveness": round(mat.liveness, 4),
            "quality": round(mat.quality, 4),
        })
    return {"faces": faces}


@router.delete("/{resident_id}")
def xoa(resident_id: str):
    return {"deleted": kho.delete(resident_id)}


@router.get("/{resident_id}")
def dem(resident_id: str):
    so_luong, thoi_diem = kho.count(resident_id)
    return {"count": so_luong, "enrolled_at": thoi_diem}
```

- [ ] **Step 4: Gắn router vào `main.py`**

Sửa `ai-service/main.py`. Thêm `import db` và `import face_routes` vào khối import ở đầu file,
rồi thêm sau dòng `ocr_service = OcrService()`:

```python
# Tao bang neu chua co. NUOT loi co chu y: Postgres sap thi phan khuon mat hong,
# nhung OCR CCCD khong dung toi database nen phai van chay duoc. Chet ca service
# vi mot tinh nang khong lien quan la tu bien mot su co thanh hai.
try:
    db.apply_schema()
except Exception as e:
    logger.error("Khong ap dung duoc schema khuon mat, cac endpoint /face se loi: %s", e)

app.include_router(face_routes.router)
```

- [ ] **Step 5: Chạy test để xác nhận nó pass**

Chạy: `cd ai-service && pytest tests/test_face_routes.py -v`
Kết quả mong đợi: PASS cả 7 test

- [ ] **Step 6: Chạy toàn bộ bộ test**

Chạy: `cd ai-service && pytest tests/ -v`
Kết quả mong đợi: tất cả PASS (các test cần ảnh mẫu sẽ SKIP nếu chưa đặt ảnh)

- [ ] **Step 7: Đưa file mới vào image**

Sửa `ai-service/Dockerfile`, dòng `COPY db.py schema.sql face_service.py ./` thành:

```dockerfile
COPY db.py schema.sql face_service.py face_repository.py face_routes.py anti_spoof.py ./
```

Bỏ dòng `COPY anti_spoof.py ./` đã thêm ở Task 3 để không lặp.

- [ ] **Step 8: Dựng container và kiểm tra thật**

```bash
cd /Users/mac/smart-apartment-platform
docker compose build ai-service
docker compose up -d postgres ai-service
docker compose exec ai-service python -c "import urllib.request; print(urllib.request.urlopen('http://localhost:8000/health').read())"
```

Kết quả mong đợi: `b'{"status":"ok"}'`

Kiểm bảng đã được tạo trong container:

```bash
docker exec srp-postgres psql -U srp_admin -d srp -c "\d ai.face_embedding"
```

Kết quả mong đợi: bảng có cột `embedding` kiểu `vector(512)` và hai index.

- [ ] **Step 9: Commit**

```bash
git add ai-service/face_routes.py ai-service/main.py ai-service/Dockerfile \
        ai-service/tests/test_face_routes.py
git commit -m "feat:[AI] Bon endpoint dang ky, nhan dang, xoa va dem khuon mat"
```

---

## Xong kế hoạch 1 thì có gì

`ai-service` đăng ký, nhận dạng 1:N và xoá khuôn mặt qua HTTP, chạy được trong container, có test cho cả phần hợp đồng HTTP lẫn chất lượng nhận dạng.

Chưa có: giao diện đăng ký cho cư dân, kiosk, áp ngưỡng, ghi `access_event`. Đó là kế hoạch 2 (backend tích hợp) và kế hoạch 3 (giao diện).

**Cổng `/api/v1/ai/face/**` lúc này vẫn đang hở qua gateway.** Kế hoạch 2 phải siết lại trước khi hệ thống chạy thật — nếu không thì bất kỳ ai đăng nhập cũng gọi được `enroll` với `resident_id` tuỳ ý, tức là tự đăng ký khuôn mặt mình vào hồ sơ người khác.
