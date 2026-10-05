"""
Chuan bi bo LFW (Labeled Faces in the Wild) thanh cau truc `folders` cho
danh_gia_nguong.py — moc tham chieu cong khai de so voi bo tu chup o cong that.

LFW la anh bao chi chup lai: dung cho NHAN DIEN, KHONG dung cho liveness.

Tai lfw.tgz (cung nguon scikit-learn dung):
  curl -L -o eval/_lfw/lfw.tgz https://ndownloader.figshare.com/files/5976018
Chay:
  python eval/chuan_bi_lfw.py --tgz eval/_lfw/lfw.tgz --out eval/_lfw/data
  python eval/danh_gia_nguong.py --mode folders --data eval/_lfw/data --out eval/ket_qua_lfw

Moi nguoi duoc chon: --enroll anh dau (sau khi xao tron theo --seed) vao enroll/, con
lai vao probe/. Chon ngau nhien co seed de lan chay sau ra dung bo cu.
"""
import argparse
import random
import shutil
import tarfile
from pathlib import Path


def chon_nguoi(anh_theo_nguoi, toi_thieu, so_nguoi, seed):
    """Nguoi co >= toi_thieu anh; lay ngau nhien so_nguoi nguoi (on dinh theo seed)."""
    du = sorted(t for t, ds in anh_theo_nguoi.items() if len(ds) >= toi_thieu)
    rng = random.Random(seed)
    rng.shuffle(du)
    return sorted(du[:so_nguoi]) if so_nguoi > 0 else sorted(du)


def main():
    ap = argparse.ArgumentParser(description="Xep LFW thanh cau truc folders cho danh_gia_nguong.py")
    ap.add_argument("--tgz", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--so-nguoi", type=int, default=200, help="0 = lay het")
    ap.add_argument("--toi-thieu", type=int, default=4, help="so anh toi thieu moi nguoi")
    ap.add_argument("--toi-da-anh", type=int, default=6, help="so anh toi da lay moi nguoi")
    ap.add_argument("--enroll", type=int, default=2, help="so anh dang ky moi nguoi")
    ap.add_argument("--seed", type=int, default=42)
    args = ap.parse_args()

    giai_nen = args.tgz.parent / "lfw"
    if not giai_nen.is_dir():
        print(f"Giai nen {args.tgz} ...", flush=True)
        with tarfile.open(args.tgz) as tf:
            tf.extractall(args.tgz.parent, filter="data")

    anh_theo_nguoi = {d.name: sorted(d.glob("*.jpg")) for d in giai_nen.iterdir() if d.is_dir()}
    chon = chon_nguoi(anh_theo_nguoi, args.toi_thieu, args.so_nguoi, args.seed)

    if args.out.exists():
        shutil.rmtree(args.out)
    rng = random.Random(args.seed)
    tong = 0
    for ten in chon:
        ds = list(anh_theo_nguoi[ten])
        rng.shuffle(ds)
        ds = ds[:args.toi_da_anh]
        for i, anh in enumerate(ds):
            loai = "enroll" if i < args.enroll else "probe"
            dich = args.out / ten / loai
            dich.mkdir(parents=True, exist_ok=True)
            shutil.copy2(anh, dich / anh.name)
            tong += 1
    print(f"Da xep {len(chon)} nguoi, {tong} anh vao {args.out} "
          f"(enroll {args.enroll}/nguoi, probe toi da {args.toi_da_anh - args.enroll}/nguoi, seed {args.seed})")


if __name__ == "__main__":
    main()
