"""
Danh gia chong gia mao (liveness / anti-spoofing) cho SRP, theo ISO/IEC 30107-3.

Chay pipeline THAT (FaceService.detect, cung model anti_spoof nhu production) tren anh
that (bona fide) va mau tan cong (presentation attack), roi xuat:
  - liveness_diem.csv      : diem liveness tung mau (nguoi, loai, tep, khung, liveness)
  - liveness_tom_tat.txt   : so mau, APCER tung loai + APCER_max + BPCER tai nguong hien hanh,
                             nguong thap nhat dat APCER_max <= 5% / 1%, diem can bang
  - liveness_phan_bo.png   : histogram diem theo loai, neu co matplotlib (khong co thi bo qua)

Cau truc du lieu (mo rong cau truc `folders` cua danh_gia_nguong.py):
  <root>/<nguoi>/probe/*.jpg|png|...            anh THAT (bona fide)
  <root>/<nguoi>/spoof/<loai_tan_cong>/*        mau gia; ten thu muc con = loai tan cong
                                                (vd in, man_hinh, video; khong co dinh)
  Tep video .mp4/.mov/.avi duoc lay --fps khung/giay (mac dinh 2), moi khung ma hoa JPEG
  roi dua vao engine.detect. Mau khong co dung mot mat bi bo qua kem ly do.

Quy uoc: "chap nhan la that" khi liveness >= t.
  APCER(loai, t) = ti le mau gia cua loai do duoc chap nhan; APCER_max = lon nhat qua cac loai.
  BPCER(t)       = ti le mau that bi coi la gia (liveness < t).

Vi du chay trong container ai-service:
  docker cp ai-service/eval srp-ai-service:/app/eval
  docker exec srp-ai-service python /app/eval/danh_gia_liveness.py --data /app/eval/data
"""
import argparse
import csv
import logging
import sys
from pathlib import Path

import numpy as np

# face_service nam cung thu muc /app trong container (hoac them vao sys.path khi chay cuc bo).
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

logging.basicConfig(level=logging.WARNING, format="%(levelname)s %(message)s")
log = logging.getLogger("danh_gia_liveness")

DUOI_ANH = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
DUOI_VIDEO = {".mp4", ".mov", ".avi"}
NGUONG_HIEN_HANH = 0.60  # = face.threshold.liveness cua access-service


# --- Ham thuan (chi numpy, test duoc khong can model) --------------------------

def apcer_bpcer(that, gia_theo_loai, t):
    """Tra dict: apcer {loai: ti le}, apcer_max, bpcer tai nguong t."""
    that = np.asarray(that, dtype=float)
    apcer = {k: float(np.mean(np.asarray(v) >= t)) for k, v in gia_theo_loai.items() if len(v)}
    return {
        "apcer": apcer,
        "apcer_max": max(apcer.values()) if apcer else float("nan"),
        "bpcer": float(np.mean(that < t)) if that.size else float("nan"),
    }


def quet_nguong_liveness(that, gia_theo_loai):
    """Quet moi diem thuc te lam nguong. Tra list (t, apcer_max, bpcer, {loai: apcer}).

    Vector hoa: sap xep roi searchsorted cho moi nguong cung luc (khong O(n*m))."""
    that = np.sort(np.asarray(that, dtype=float))
    gia = {k: np.sort(np.asarray(v, dtype=float)) for k, v in gia_theo_loai.items() if len(v)}
    tat_ca = [that] + list(gia.values())
    moc = np.unique(np.concatenate(tat_ca)) if any(a.size for a in tat_ca) else np.array([])
    if moc.size == 0:
        return []
    # side="left": searchsorted = so mau < t  -> so mau >= t la n - do
    if that.size:
        bpcer = np.searchsorted(that, moc, side="left") / that.size
    else:
        bpcer = np.full(moc.shape, np.nan)
    apcer = {k: (a.size - np.searchsorted(a, moc, side="left")) / a.size for k, a in gia.items()}
    if apcer:
        apcer_max = np.max(np.stack(list(apcer.values())), axis=0)
    else:
        apcer_max = np.full(moc.shape, np.nan)
    return [
        (float(t), float(am), float(bp), {k: float(v[i]) for k, v in apcer.items()})
        for i, (t, am, bp) in enumerate(zip(moc, apcer_max, bpcer))
    ]


def nguong_tai_apcer(bang, muc):
    """Nguong thap nhat co apcer_max <= muc, kem bpcer tai do. Tra (t, apcer_max, bpcer) hoac None."""
    dat = [(t, am, bp) for t, am, bp, _ in bang if not np.isnan(am) and am <= muc]
    return min(dat, key=lambda x: x[0]) if dat else None


def diem_can_bang(bang):
    """Diem |apcer_max - bpcer| nho nhat. Tra (gia_tri, nguong); gia_tri = trung binh hai chi so."""
    kha = [(abs(am - bp), (am + bp) / 2, t) for t, am, bp, _ in bang
           if not (np.isnan(am) or np.isnan(bp))]
    if not kha:
        return None, None
    _, v, t = min(kha, key=lambda x: x[0])
    return v, t


# --- Nap mau ------------------------------------------------------------------

def _tep_trong(thu_muc: Path, duoi):
    return sorted(p for p in thu_muc.iterdir() if p.is_file() and p.suffix.lower() in duoi)


def _liveness_mot_mat(engine, du_lieu: bytes):
    """Tra (liveness, None) neu dung mot mat; (None, ly_do) neu bo qua."""
    from face_service import AnhKhongDocDuoc  # nap muon de test khong keo theo model
    try:
        mats = engine.detect(du_lieu)
    except AnhKhongDocDuoc:
        return None, "khong doc duoc anh"
    if not mats:
        return None, "khong thay mat"
    if len(mats) > 1:
        return None, f"thay {len(mats)} mat, can anh mot nguoi"
    return float(mats[0].liveness), None


def _khung_video(duong_dan: Path, fps: float):
    """Sinh (chi_so_khung, bytes_jpeg), lay xap xi `fps` khung moi giay."""
    import cv2
    cap = cv2.VideoCapture(str(duong_dan))
    try:
        fps_goc = cap.get(cv2.CAP_PROP_FPS) or 30.0
        buoc = max(1, int(round(fps_goc / fps)))
        i = 0
        while True:
            ok, khung = cap.read()
            if not ok:
                break
            if i % buoc == 0:
                ok_mh, buf = cv2.imencode(".jpg", khung)
                if ok_mh:
                    yield i, buf.tobytes()
            i += 1
    finally:
        cap.release()


def gom_mau(root: Path, engine, fps: float = 2):
    """Tra (rows, that, gia_theo_loai, bo_qua).

    rows: moi mau mot dict {nguoi, loai, tep, khung, liveness}; loai = 'that' hoac ten loai tan cong.
    bo_qua: {loai: so mau bi bo qua}."""
    rows, bo_qua = [], {}

    def them(nguoi, loai, tep, khung, du_lieu):
        live, ly_do = _liveness_mot_mat(engine, du_lieu)
        if live is None:
            log.warning("BO QUA %s%s: %s", tep, f" (khung {khung})" if khung != "" else "", ly_do)
            bo_qua[loai] = bo_qua.get(loai, 0) + 1
            return
        rows.append({"nguoi": nguoi, "loai": loai, "tep": str(tep), "khung": khung,
                     "liveness": round(live, 4)})

    def xu_ly(nguoi, loai, tep: Path):
        if tep.suffix.lower() in DUOI_VIDEO:
            for i, jpg in _khung_video(tep, fps):
                them(nguoi, loai, tep, i, jpg)
        else:
            them(nguoi, loai, tep, "", tep.read_bytes())

    for nguoi_dir in sorted(p for p in Path(root).iterdir() if p.is_dir()):
        probe = nguoi_dir / "probe"
        if probe.is_dir():
            for tep in _tep_trong(probe, DUOI_ANH):
                xu_ly(nguoi_dir.name, "that", tep)
        spoof = nguoi_dir / "spoof"
        if spoof.is_dir():
            for loai_dir in sorted(p for p in spoof.iterdir() if p.is_dir()):
                for tep in _tep_trong(loai_dir, DUOI_ANH | DUOI_VIDEO):
                    xu_ly(nguoi_dir.name, loai_dir.name, tep)

    that = np.array([r["liveness"] for r in rows if r["loai"] == "that"], dtype=float)
    gia = {}
    for r in rows:
        if r["loai"] != "that":
            gia.setdefault(r["loai"], []).append(r["liveness"])
    gia = {k: np.array(v, dtype=float) for k, v in sorted(gia.items())}
    return rows, that, gia, bo_qua


# --- Xuat ---------------------------------------------------------------------

def ghi_csv(rows, duong_dan):
    with open(duong_dan, "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=["nguoi", "loai", "tep", "khung", "liveness"])
        w.writeheader()
        w.writerows(rows)


def ve_bieu_do(that, gia_theo_loai, nguong, out_dir):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        log.warning("Khong co matplotlib -> bo qua bieu do (pip install matplotlib de co PNG).")
        return []
    fig, ax = plt.subplots(figsize=(7, 4))
    bins = np.linspace(0, 1, 21)
    if that.size:
        ax.hist(that, bins=bins, alpha=0.6, color="#22c55e", label=f"that (n={that.size})")
    mau = ["#f43f5e", "#f59e0b", "#3b82f6", "#a855f7", "#14b8a6"]
    for i, (k, v) in enumerate(gia_theo_loai.items()):
        ax.hist(v, bins=bins, alpha=0.5, color=mau[i % len(mau)], label=f"{k} (n={len(v)})")
    ax.axvline(nguong, color="k", ls="--", lw=1, label=f"nguong {nguong}")
    ax.set_xlabel("Liveness"); ax.set_ylabel("So mau"); ax.legend(); ax.set_title("Phan bo diem liveness")
    fig.tight_layout()
    p = out_dir / "liveness_phan_bo.png"
    fig.savefig(p, dpi=120); plt.close(fig)
    return [p]


def viet_tom_tat(that, gia, bo_qua, nguong, out_dir):
    bang = quet_nguong_liveness(that, gia)
    d = ["=== DANH GIA CHONG GIA MAO (LIVENESS) - ISO/IEC 30107-3 ===",
         "Chap nhan la that khi liveness >= nguong.", "",
         "--- So mau ---",
         f"that (bona fide) : {that.size}  (bo qua {bo_qua.get('that', 0)})"]
    for k, v in gia.items():
        d.append(f"tan cong {k:<10}: {len(v)}  (bo qua {bo_qua.get(k, 0)})")
    for k, n in bo_qua.items():
        if k != "that" and k not in gia:
            d.append(f"tan cong {k:<10}: 0  (bo qua {n})")
    d.append("")
    r = apcer_bpcer(that, gia, nguong)
    d.append(f"--- Tai nguong hien hanh {nguong} ---")
    for k, v in r["apcer"].items():
        d.append(f"APCER[{k}] = {v:.4f}")
    d.append(f"APCER_max = {r['apcer_max']:.4f}")
    d.append(f"BPCER     = {r['bpcer']:.4f}")
    d.append("")
    d.append("--- Nguong de nghi ---")
    for muc in (0.05, 0.01):
        kq = nguong_tai_apcer(bang, muc)
        if kq:
            t, am, bp = kq
            d.append(f"Nguong thap nhat APCER_max <= {muc:.0%}: {t:.4f} (APCER_max={am:.4f}, BPCER={bp:.4f})")
        else:
            d.append(f"Nguong thap nhat APCER_max <= {muc:.0%}: khong dat duoc voi bo du lieu nay")
    v, t = diem_can_bang(bang)
    if t is not None:
        d.append(f"Diem can bang APCER_max = BPCER: ~{v:.4f} tai nguong {t:.4f}")
    d.append("")
    d.append("LUU Y: nguong tinh tren du lieu tu chup (camera, anh sang, thiet bi tan cong cua nhom) "
             "co the khong dung cho camera khac; chi dung de minh hoa va chon nguong cho he thong nay.")
    noi_dung = "\n".join(d) + "\n"
    (out_dir / "liveness_tom_tat.txt").write_text(noi_dung, encoding="utf-8")
    return noi_dung


# --- main ---------------------------------------------------------------------

def main():
    ap = argparse.ArgumentParser(description="Danh gia chong gia mao (liveness) SRP: APCER/BPCER")
    ap.add_argument("--data", required=True, type=Path, help="Thu muc du lieu co nhan")
    ap.add_argument("--out", type=Path, default=None, help="Thu muc ket qua (mac dinh <data>/ket_qua)")
    ap.add_argument("--liveness", type=float, default=NGUONG_HIEN_HANH,
                    help="Nguong liveness hien hanh (giong face.threshold.liveness cua access-service)")
    ap.add_argument("--fps", type=float, default=2, help="So khung/giay lay tu video")
    args = ap.parse_args()

    if not args.data.is_dir():
        ap.error(f"Khong thay thu muc du lieu: {args.data}")
    out_dir = args.out or (args.data / "ket_qua")
    out_dir.mkdir(parents=True, exist_ok=True)

    from face_service import FaceService
    print("Nap model (buffalo_l + anti_spoof)...", flush=True)
    engine = FaceService()

    print("Gom mau + tinh liveness...", flush=True)
    rows, that, gia, bo_qua = gom_mau(args.data, engine, args.fps)
    ghi_csv(rows, out_dir / "liveness_diem.csv")

    if that.size == 0 or not gia:
        thieu = "anh that (probe/)" if that.size == 0 else "mau tan cong (spoof/<loai>/)"
        print(f"LOI: khong co {thieu} hop le -> khong tinh duoc APCER/BPCER.", file=sys.stderr)
        return 1

    ve_bieu_do(that, gia, args.liveness, out_dir)
    tom_tat = viet_tom_tat(that, gia, bo_qua, args.liveness, out_dir)
    print("\n" + tom_tat)
    print(f"Da ghi: {out_dir}/liveness_diem.csv, liveness_tom_tat.txt" +
          (", liveness_phan_bo.png" if (out_dir / "liveness_phan_bo.png").exists() else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
