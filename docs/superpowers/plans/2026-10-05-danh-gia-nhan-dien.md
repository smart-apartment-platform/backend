# Đánh giá thực nghiệm nhận diện — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development. Steps use `- [ ]`.

**Goal:** Công cụ đánh giá ngưỡng nhận diện (sửa + chạy được ở quy mô LFW), công cụ đánh giá chống giả mạo
(APCER/BPCER), và số liệu tham chiếu LFW có commit.

**Spec:** `docs/superpowers/specs/2026-10-05-danh-gia-nhan-dien-design.md`

**Tech:** Python 3.11, numpy, opencv (`cv2`, có sẵn trong ai-service), InsightFace qua `face_service.FaceService`,
pytest. Chạy cục bộ bằng `ai-service/venv` của checkout chính:
`PY=/Users/mac/smart-apartment-platform/ai-service/venv/bin/python`.

## Global Constraints
- Thư mục làm việc: `/Users/mac/smart-apartment-platform/.claude/worktrees/danh-gia` (nhánh `feat/danh-gia-nhan-dien`).
  Git: dùng `/usr/bin/git`, lệnh đơn giản, chạy từ gốc worktree.
- Model `ai-service/models/anti_spoof.onnx` không nằm trong git: tạo symlink tới
  `/Users/mac/smart-apartment-platform/ai-service/models/anti_spoof.onnx` (không commit symlink).
- Không commit ảnh người thật; `eval/data/`, `eval/_lfw/`, `eval/ket_qua/` bị gitignore.
- Comment/tên hàm tiếng Việt không dấu như `danh_gia_nguong.py`; tài liệu `.md` tiếng Việt có dấu.
- Định nghĩa chỉ số: FAR = tỉ lệ impostor `>= t`; FRR = tỉ lệ genuine `< t`; liveness "chấp nhận là thật"
  khi `>= t`; APCER(loại) = tỉ lệ mẫu giả loại đó `>= t`; BPCER = tỉ lệ mẫu thật `< t`.
- Commit: `<type>:[AI][Eval] <tóm tắt không dấu>` + `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.

## Task 1: Đưa eval vào git, sửa `danh_gia_nguong.py`, vector hóa quét ngưỡng
- [ ] `.gitignore` (ai-service): thêm `eval/data/`, `eval/_lfw/`, `eval/ket_qua/`.
- [ ] Test (đỏ) `ai-service/tests/test_danh_gia_metrics.py`: import `eval/danh_gia_nguong.py` qua
      `importlib` (thư mục `eval` không phải package); kiểm `far_frr`, `tim_eer`, `nguong_tai_far` trên dữ
      liệu nhỏ biết trước; `quet_nguong` vector hóa cho kết quả giống hệt cách tính cũ
      (`[(t, mean(imp>=t), mean(gen<t)) for t in unique(concat)]`) trên mảng ngẫu nhiên 300/2000 phần tử;
      `quet_nguong` với 200k impostor chạy < 2 giây.
- [ ] Sửa dòng 1 `co"""` → `"""`; `quet_nguong` vector hóa bằng `np.sort` + `np.searchsorted`; ROC tỉa
      ≤ 2000 điểm; dòng gợi ý cuối tóm tắt trỏ `danh_gia_liveness.py`.
- [ ] Xanh, commit.

## Task 2: `danh_gia_liveness.py` + test
- [ ] Hàm thuần: `apcer_bpcer(that, gia_theo_loai, t)`, `quet_nguong_liveness(that, gia_theo_loai)`,
      `nguong_tai_apcer(bang, muc)`, `diem_can_bang(bang)`; nạp dữ liệu `gom_mau(root, engine)` theo cấu
      trúc trong spec 2.2 (mp4 → 2 khung/giây bằng `cv2.VideoCapture`, mã hóa JPEG rồi đưa `engine.detect`).
- [ ] Báo cáo `liveness_tom_tat.txt`, `liveness_diem.csv`, biểu đồ nếu có matplotlib; CLI `--data --out --liveness 0.60 --fps 2`.
- [ ] Test (không model) trong `tests/test_danh_gia_metrics.py`: số liệu tổng hợp; engine giả cho `gom_mau`
      (thư mục tạm có ảnh/mp4 nhỏ tạo bằng cv2) kiểm tách loại + trích khung video.
- [ ] Xanh, commit.

## Task 3: LFW — `chuan_bi_lfw.py` + chạy mốc tham chiếu
- [ ] Script: giải nén `eval/_lfw/lfw.tgz`, chọn người ≥ 4 ảnh, `--so-nguoi 200 --toi-da-anh 6 --seed 42`,
      xếp `eval/_lfw/data/<ten>/{enroll(2),probe}`.
- [ ] Chạy `danh_gia_nguong.py --mode folders --data eval/_lfw/data --out eval/ket_qua_lfw`; commit
      `ket_qua_lfw/` (csv/txt/png, không ảnh).

## Task 4: Tài liệu
- [ ] README: phần liveness, phần LFW (lệnh, cách đọc, giới hạn), số liệu LFW tóm tắt.
- [ ] HUONG_DAN_CHUP_DU_LIEU: mục chụp 3 loại tấn công; cập nhật lệnh chạy cả hai script.
- [ ] Commit; cập nhật `docs/y-tuong-nhan-dang-anh.md` (mục 1: công cụ xong, còn chờ dữ liệu thật).
