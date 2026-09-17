# Model chong gia mao khuon mat (anti-spoofing)

`anti_spoof.onnx` la file nhi phan lon, KHONG commit vao git (xem `.gitignore`
goc, luat `*.onnx`). Docker image tu tai file nay luc build (xem `Dockerfile`).
De phat trien cuc bo, tai va kiem SHA-256 nhu sau:

```bash
curl -L -o ai-service/models/anti_spoof.onnx \
  https://github.com/yakhyo/face-anti-spoofing/releases/download/weights/MiniFASNetV2.onnx

shasum -a 256 ai-service/models/anti_spoof.onnx
# Phai khop dung:
# b32929adc2d9c34b9486f8c4c7bc97c1b69bc0ea9befefc380e4faae4e463907
```

Thieu file nay thi cac test nap model that (`@pytest.mark.can_model`) tu skip,
cac test con lai van chay.

## Nguon goc va giay phep

| | |
|---|---|
| Model | MiniFASNetV2, du an Silent-Face-Anti-Spoofing cua Minivision (`minivision-ai/Silent-Face-Anti-Spoofing`), ten goc `2.7_80x80_MiniFASNetV2` |
| Ban ONNX | export boi `yakhyo/face-anti-spoofing`, release `weights`, asset `MiniFASNetV2.onnx` (1 743 581 byte) |
| SHA-256 | `b32929adc2d9c34b9486f8c4c7bc97c1b69bc0ea9befefc380e4faae4e463907` — trung voi `digest` GitHub bao cho asset do |
| Giay phep | Apache License 2.0 (ca kho goc minivision-ai lan kho export yakhyo) |
| Vao / ra | `input` `[batch, 3, 80, 80]` float32 → `output` `[batch, 3]` float32 (logit, chua softmax) |
| Tien xu ly | vung cat chu nhat noi rong toi da 2.7 lan quanh bbox theo dung `_get_new_box` cua minivision (xem `anti_spoof.py`), resize 80×80, giu BGR, KHONG chia 255, HWC → CHW |

Luu y minh bach: file `.pth` yakhyo dang lai (1 883 219 byte) khac so byte voi
`.pth` goc cua minivision (1 849 453 byte), nhieu kha nang chi do khac dinh dang
`torch.save` (bo tien to `module.` cua DataParallel). Khong so duoc tung tensor vi
du an khong cai torch; thay vao do da kiem HANH VI cua dung file `.onnx` nay
(bang chung 3 ben duoi).

## Bang chung "lop 1 = mat that"

Output co 3 lop `[gia kieu 1, THAT, gia kieu 2]`. `anti_spoof.py` lay `xac_suat[1]`.

1. **Ma goc cua tac gia model** — `test.py` cua minivision-ai, commit
   `b6d5f04ad78778917853b25c778acef6d5626d15`:
   `if label == 1: print("Image '{}' is Real Face. ...")`.
   https://github.com/minivision-ai/Silent-Face-Anti-Spoofing/blob/b6d5f04ad78778917853b25c778acef6d5626d15/test.py
2. **Ma cua nguoi export ONNX** — `onnx_inference.py` va `main.py` cua yakhyo, commit
   `aea85c1fa14e4d52a7910af75d59ef51e62a2267`:
   `"label": "Real" if label_idx == 1 else "Fake"`.
   https://github.com/yakhyo/face-anti-spoofing/blob/aea85c1fa14e4d52a7910af75d59ef51e62a2267/onnx_inference.py
3. **Thuc nghiem tren dung file nay** — chay pipeline that `FaceService.detect()` tren
   anh mau chinh chu cua kho (bang ben duoi), diem `liveness` = `xac_suat[1]`:

   | Anh | Nhan cua tac gia | liveness |
   |---|---|---|
   | `image_T1.jpg` | that | 0.9999 |
   | `image_F1.jpg` | gia | 0.0048 |
   | `image_F2.jpg` | gia | 0.0027 |

   Test `test_anh_mau_chinh_chu_mat_that_cao_hon_han_anh_gia` khoa dieu nay: doi
   `xac_suat[1]` thanh `xac_suat[0]` thi test do.

## Anh mau dung cho test tu dong

`tests/conftest.py` (fixture `anh_mau_chinh_chu`) tai hai anh duoi day luc chay test
vao `tests/.cache_anh_mau/` (da gitignore), kiem SHA-256, dung lai ban da tai. Khong
co mang hoac sai hash thi test skip kem ly do, khong bao gio fail vi mang.

| File | Nguon | SHA-256 |
|---|---|---|
| `image_T1.jpg` (that) | `assets/image_T1.jpg` | `f4455149f488f76205fdee5499ec5261d08ef6279a1cff7b778ea85405331e94` |
| `image_F1.jpg` (gia) | `assets/image_F1.jpg` | `4b11b5d7a8a8e4a88f5f16a5426a0a7692e39e5bb45bb03b4ebe5e1606336860` |

- Kho: https://github.com/yakhyo/face-anti-spoofing — ghim commit
  `aea85c1fa14e4d52a7910af75d59ef51e62a2267` (khong dung nhanh `main`).
- URL tai: `https://raw.githubusercontent.com/yakhyo/face-anti-spoofing/aea85c1fa14e4d52a7910af75d59ef51e62a2267/assets/<ten file>`
- Giay phep: Apache License 2.0.

Day la anh ben thu ba CHI de khoa loi dao lop trong test tu dong. Chung KHONG thay
the bo anh nhom tu chup cho chuong thuc nghiem (`tests/fixtures/README.md`).
