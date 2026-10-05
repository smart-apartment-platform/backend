"""
Danh gia nguong nhan dien khuon mat cho SRP (chuong thuc nghiem khoa luan).

Chay pipeline THAT (FaceService.detect, cung model buffalo_l nhu production) tren
mot bo anh co nhan, tinh similarity cap cung-nguoi / khac-nguoi roi xuat:
  - diem_so.csv    : diem tung anh thu (genuine, best impostor, rank-1, liveness)
  - tom_tat.txt    : EER + nguong EER, nguong tai FAR muc tieu, rank-1, phan ra 3 bang
  - roc.png, phan_bo_diem.png : neu co matplotlib (khong co thi bo qua, van xuat so lieu)

KHONG dung Postgres/pgvector: vector da chuan hoa L2 trong face_service nen
similarity = tich vo huong; so sanh trong bo nho bang numpy la du va tach han
khoi moi truong chay that.

Hai kieu du lieu dau vao:
  --mode folders  <root>/<ten_nguoi>/enroll/*.jpg  va  <root>/<ten_nguoi>/probe/*.jpg
  --mode flat     <root>/<ten_nguoi>_<so>.jpg  (ten nguoi = phan truoc dau '_' cuoi;
                  tach enroll/probe bang --enroll-k)

Vi du chay trong container ai-service:
  docker cp ai-service/eval srp-ai-service:/app/eval
  docker exec srp-ai-service python /app/eval/danh_gia_nguong.py --data /app/eval/data --mode flat
"""
import argparse
import csv
import logging
import sys
from pathlib import Path

import numpy as np

# face_service nam cung thu muc /app trong container (hoac them vao sys.path khi chay cuc bo).
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from face_service import FaceService, AnhKhongDocDuoc  # noqa: E402

logging.basicConfig(level=logging.WARNING, format="%(levelname)s %(message)s")
log = logging.getLogger("danh_gia_nguong")

DUOI_ANH = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


# --- Nap anh -> embedding -----------------------------------------------------

def nap_embedding(engine: FaceService, duong_dan: Path):
    """Tra (embedding, liveness) cho anh dung MOT mat. Tra (None, ly_do) neu bo qua.

    Giong het rang buoc cua /face/enroll: anh phai co dung mot nguoi, neu khong thi
    khong biet vector thuoc ve ai."""
    try:
        mats = engine.detect(duong_dan.read_bytes())
    except AnhKhongDocDuoc:
        return None, "khong doc duoc anh"
    if not mats:
        return None, "khong thay mat"
    if len(mats) > 1:
        return None, f"thay {len(mats)} mat, can anh mot nguoi"
    m = mats[0]
    return (np.asarray(m.embedding, dtype=np.float32), float(m.liveness)), None


# --- Gom du lieu co nhan ------------------------------------------------------

def _anh_trong(thu_muc: Path):
    return sorted(p for p in thu_muc.iterdir() if p.is_file() and p.suffix.lower() in DUOI_ANH)


def gom_du_lieu(root: Path, mode: str, enroll_k: int, engine: FaceService):
    """Tra dict: ten_nguoi -> {"enroll": [vec...], "probe": [(ten_file, vec, liveness)...]}.

    enroll_k = -1 nghia la lay nua so anh (lam tron len) lam enroll, con lai la probe.
    """
    tho = {}  # ten_nguoi -> list[(ten_file, vec, liveness)]
    if mode == "folders":
        for nguoi_dir in sorted(p for p in root.iterdir() if p.is_dir()):
            for loai in ("enroll", "probe"):
                sub = nguoi_dir / loai
                if not sub.is_dir():
                    continue
                for anh in _anh_trong(sub):
                    kq, ly_do = nap_embedding(engine, anh)
                    if kq is None:
                        log.warning("BO QUA %s: %s", anh, ly_do)
                        continue
                    vec, live = kq
                    tho.setdefault(nguoi_dir.name, {"enroll": [], "probe": []})
                    if loai == "enroll":
                        tho[nguoi_dir.name]["enroll"].append(vec)
                    else:
                        tho[nguoi_dir.name]["probe"].append((anh.name, vec, live))
        return {k: v for k, v in tho.items()}

    # mode flat: gom theo tien to ten file truoc dau '_' cuoi cung.
    gom = {}  # ten_nguoi -> list[(ten_file, vec, live)]
    for anh in _anh_trong(root):
        ten = anh.stem.rsplit("_", 1)[0] if "_" in anh.stem else anh.stem
        kq, ly_do = nap_embedding(engine, anh)
        if kq is None:
            log.warning("BO QUA %s: %s", anh, ly_do)
            continue
        vec, live = kq
        gom.setdefault(ten, []).append((anh.name, vec, live))

    ket = {}
    for ten, ds in gom.items():
        ds.sort()  # on dinh theo ten file
        k = (len(ds) + 1) // 2 if enroll_k < 0 else min(enroll_k, len(ds))
        ket[ten] = {
            "enroll": [v for _, v, _ in ds[:k]],
            "probe": ds[k:],
        }
    return ket


# --- Cham diem 1:N (giong kho.identify + quyet dinh cua access-service) --------

def diem_voi_gallery(vec_probe, enroll_list):
    """Diem cua mot probe voi gallery cua MOT nguoi = max similarity tren cac vector
    enroll cua nguoi do (dung nhu production: lay mat khop nhat)."""
    if not enroll_list:
        return None
    G = np.stack(enroll_list)          # (n, 512), da chuan hoa L2
    return float(np.max(G @ vec_probe))  # cosine = tich vo huong


def cham_toan_bo(du_lieu):
    """Tra (rows, genuine, impostor). rows la chi tiet tung probe; genuine/impostor
    la hai danh sach diem de ve ROC / tinh EER."""
    rows, genuine, impostor = [], [], []
    ten_nguoi = list(du_lieu.keys())
    for that in ten_nguoi:
        for ten_file, vec, live in du_lieu[that]["probe"]:
            diem = {g: diem_voi_gallery(vec, du_lieu[g]["enroll"]) for g in ten_nguoi}
            diem = {g: s for g, s in diem.items() if s is not None}
            if not diem:
                continue
            khop = max(diem, key=diem.get)          # nguoi co diem cao nhat (closed-set)
            dg = diem.get(that)                       # diem voi CHINH nguoi that
            d_imp = [s for g, s in diem.items() if g != that]
            best_imp = max(d_imp) if d_imp else None
            if dg is not None:
                genuine.append(dg)
            impostor.extend(d_imp)
            rows.append({
                "anh": ten_file, "nguoi_that": that, "khop": khop,
                "diem_genuine": round(dg, 4) if dg is not None else "",
                "diem_impostor_cao_nhat": round(best_imp, 4) if best_imp is not None else "",
                "rank1_dung": int(khop == that),
                "liveness": round(live, 4),
            })
    return rows, np.array(genuine), np.array(impostor)


# --- Chi so -------------------------------------------------------------------

def far_frr(genuine, impostor, nguong):
    """FAR = ti le impostor BI CHAP NHAN (>= nguong); FRR = ti le genuine BI TU CHOI."""
    far = float(np.mean(impostor >= nguong)) if impostor.size else float("nan")
    frr = float(np.mean(genuine < nguong)) if genuine.size else float("nan")
    return far, frr


def quet_nguong(genuine, impostor):
    """Quet moi nguong la cac diem thuc te, tra list (nguong, far, frr).

    Vector hoa bang sap xep + searchsorted: tinh lai mean cho tung nguong la O(n*m),
    voi LFW (~10^6 cap khac-nguoi) chay hang gio. Cung dinh nghia voi far_frr:
    FAR = so impostor >= t, FRR = so genuine < t."""
    moc = np.unique(np.concatenate([genuine, impostor]))
    g = np.sort(genuine)
    i = np.sort(impostor)
    far = (i.size - np.searchsorted(i, moc, side="left")) / i.size if i.size else np.full(moc.size, np.nan)
    frr = np.searchsorted(g, moc, side="left") / g.size if g.size else np.full(moc.size, np.nan)
    return [(float(t), float(a), float(r)) for t, a, r in zip(moc, far, frr)]


def tim_eer(bang):
    """EER: diem |FAR - FRR| nho nhat. Tra (eer, nguong_eer)."""
    kha = [(abs(far - frr), (far + frr) / 2, t) for t, far, frr in bang
           if not (np.isnan(far) or np.isnan(frr))]
    if not kha:
        return None, None
    _, eer, t = min(kha, key=lambda x: x[0])
    return eer, t


def nguong_tai_far(bang, far_muc_tieu):
    """Nguong thap nhat con giu FAR <= muc tieu, kem FRR tai do."""
    dat = [(t, far, frr) for t, far, frr in bang if not np.isnan(far) and far <= far_muc_tieu]
    if not dat:
        return None
    t, far, frr = min(dat, key=lambda x: x[0])  # nguong thap nhat -> FRR thap nhat
    return t, far, frr


def phan_ra_bang(diem, auto_allow, ask_guard):
    """Phan ra mot danh sach diem thanh 3 bang quyet dinh cua access-service."""
    d = np.asarray(diem, dtype=float)
    n = d.size or 1
    return {
        "cho_qua": float(np.mean(d >= auto_allow)),
        "hoi_bao_ve": float(np.mean((d >= ask_guard) & (d < auto_allow))),
        "tu_choi": float(np.mean(d < ask_guard)),
        "so_luong": int(d.size),
    }


# --- Xuat ---------------------------------------------------------------------

def ghi_csv(rows, duong_dan):
    cot = ["anh", "nguoi_that", "khop", "diem_genuine",
           "diem_impostor_cao_nhat", "rank1_dung", "liveness"]
    with open(duong_dan, "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=cot)
        w.writeheader()
        w.writerows(rows)


def ve_bieu_do(genuine, impostor, bang, out_dir):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        log.warning("Khong co matplotlib -> bo qua bieu do (pip install matplotlib de co PNG).")
        return []
    ve = []
    # Phan bo diem
    fig, ax = plt.subplots(figsize=(7, 4))
    if genuine.size:
        ax.hist(genuine, bins=40, density=True, alpha=0.6, label=f"Cung nguoi (n={genuine.size})", color="#22c55e")
    if impostor.size:
        ax.hist(impostor, bins=80, density=True, alpha=0.6, label=f"Khac nguoi (n={impostor.size})", color="#f43f5e")
    # density: so cap khac-nguoi gap hang tram lan cung-nguoi, dem tho thi cot xanh bien mat.
    ax.set_xlabel("Similarity"); ax.set_ylabel("Mat do"); ax.legend(); ax.set_title("Phan bo diem")
    fig.tight_layout(); p = out_dir / "phan_bo_diem.png"; fig.savefig(p, dpi=120); plt.close(fig); ve.append(p)
    # ROC
    if impostor.size and genuine.size:
        # Bang co the den hang trieu dong (LFW) — ve toi da ~2000 diem la du min.
        buoc = max(1, len(bang) // 2000)
        mau = bang[::buoc]
        far = [b[1] for b in mau]; tar = [1 - b[2] for b in mau]
        fig, ax = plt.subplots(figsize=(5, 5))
        ax.plot(far, tar, "-o", ms=3, color="#3b82f6")
        ax.plot([0, 1], [0, 1], "--", color="#94a3b8", lw=1)
        ax.set_xlabel("FAR (nham chap nhan)"); ax.set_ylabel("TAR = 1 - FRR")
        ax.set_title("ROC"); ax.set_xlim(0, 1); ax.set_ylim(0, 1)
        fig.tight_layout(); p = out_dir / "roc.png"; fig.savefig(p, dpi=120); plt.close(fig); ve.append(p)
    return ve


def viet_tom_tat(du_lieu, rows, genuine, impostor, args, out_dir):
    bang = quet_nguong(genuine, impostor) if (genuine.size and impostor.size) else []
    dong = []
    dong.append("=== DANH GIA NGUONG NHAN DIEN KHUON MAT ===")
    dong.append(f"So nguoi (identity) : {len(du_lieu)}")
    dong.append(f"Anh enroll          : {sum(len(v['enroll']) for v in du_lieu.values())}")
    dong.append(f"Anh probe (thu)     : {sum(len(v['probe']) for v in du_lieu.values())}")
    dong.append(f"So cap cung-nguoi   : {genuine.size}")
    dong.append(f"So cap khac-nguoi   : {impostor.size}")
    rank1 = np.mean([r["rank1_dung"] for r in rows]) if rows else float("nan")
    dong.append(f"Rank-1 (closed-set) : {rank1:.4f}" if rows else "Rank-1              : (khong co probe)")
    dong.append("")
    if genuine.size:
        dong.append(f"Diem cung-nguoi : min={genuine.min():.4f} tb={genuine.mean():.4f} max={genuine.max():.4f}")
    if impostor.size:
        dong.append(f"Diem khac-nguoi : min={impostor.min():.4f} tb={impostor.mean():.4f} max={impostor.max():.4f}")
    dong.append("")
    if bang:
        eer, t_eer = tim_eer(bang)
        dong.append(f"EER             : {eer:.4f} tai nguong ~ {t_eer:.4f}")
        for far_mt in (0.01, 0.001):
            kq = nguong_tai_far(bang, far_mt)
            if kq:
                t, far, frr = kq
                dong.append(f"Nguong @FAR<={far_mt:<6}: {t:.4f}  (FAR thuc={far:.4f}, FRR={frr:.4f})")
            else:
                dong.append(f"Nguong @FAR<={far_mt:<6}: khong dat duoc voi bo du lieu nay")
    else:
        dong.append("EER/ROC         : KHONG tinh duoc — can >= 2 nguoi va co cap khac-nguoi.")
    dong.append("")
    dong.append(f"--- Phan ra 3 bang voi nguong hien tai (auto-allow={args.auto_allow}, ask-guard={args.ask_guard}) ---")
    if genuine.size:
        g = phan_ra_bang(genuine, args.auto_allow, args.ask_guard)
        dong.append(f"Nguoi THAT : cho_qua={g['cho_qua']:.3f}  hoi_bao_ve={g['hoi_bao_ve']:.3f}  tu_choi={g['tu_choi']:.3f}")
    if impostor.size:
        i = phan_ra_bang(impostor, args.auto_allow, args.ask_guard)
        dong.append(f"Mao danh   : cho_qua={i['cho_qua']:.3f} (LOT!)  hoi_bao_ve={i['hoi_bao_ve']:.3f}  tu_choi={i['tu_choi']:.3f}")
    dong.append("")
    live = [r["liveness"] for r in rows]
    if live:
        dong.append(f"Liveness probe (anh that): min={min(live):.4f} tb={np.mean(live):.4f} max={max(live):.4f}")
        dong.append("  (De dinh nguong liveness can them anh gia — chay eval/danh_gia_liveness.py.)")

    noi_dung = "\n".join(dong) + "\n"
    (out_dir / "tom_tat.txt").write_text(noi_dung, encoding="utf-8")
    return noi_dung


# --- main ---------------------------------------------------------------------

def main():
    ap = argparse.ArgumentParser(description="Danh gia nguong nhan dien khuon mat SRP")
    ap.add_argument("--data", required=True, type=Path, help="Thu muc du lieu co nhan")
    ap.add_argument("--mode", choices=["flat", "folders"], default="flat")
    ap.add_argument("--enroll-k", type=int, default=-1,
                    help="(mode flat) so anh dau moi nguoi dung lam enroll; -1 = nua (lam tron len)")
    ap.add_argument("--out", type=Path, default=None, help="Thu muc ket qua (mac dinh <data>/ket_qua)")
    ap.add_argument("--auto-allow", type=float, default=0.55, help="Nguong cho qua (giong access-service)")
    ap.add_argument("--ask-guard", type=float, default=0.40, help="Nguong hoi bao ve")
    args = ap.parse_args()

    if not args.data.is_dir():
        ap.error(f"Khong thay thu muc du lieu: {args.data}")
    out_dir = args.out or (args.data / "ket_qua")
    out_dir.mkdir(parents=True, exist_ok=True)

    print(f"Nap model (buffalo_l)... ", flush=True)
    engine = FaceService()

    print("Gom du lieu + embedding...", flush=True)
    du_lieu = gom_du_lieu(args.data, args.mode, args.enroll_k, engine)
    du_lieu = {k: v for k, v in du_lieu.items() if v["enroll"]}  # bo nguoi khong co anh enroll
    if not du_lieu:
        print("KHONG co nguoi nao co anh enroll hop le. Dung.", file=sys.stderr)
        return 1

    rows, genuine, impostor = cham_toan_bo(du_lieu)
    ghi_csv(rows, out_dir / "diem_so.csv")
    bang = quet_nguong(genuine, impostor) if (genuine.size and impostor.size) else []
    ve_bieu_do(genuine, impostor, bang, out_dir)
    tom_tat = viet_tom_tat(du_lieu, rows, genuine, impostor, args, out_dir)

    print("\n" + tom_tat)
    print(f"Da ghi: {out_dir}/diem_so.csv, tom_tat.txt" +
          (", roc.png, phan_bo_diem.png" if (out_dir / 'roc.png').exists() else ""))
    if len(du_lieu) < 2:
        print("\nLUU Y: chi co 1 nguoi -> khong co cap khac-nguoi, chi kiem duoc luong chay. "
              "Them >= 10 nguoi de ROC/EER co y nghia.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
