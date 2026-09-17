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

Model: MiniFASNetV2 (Silent-Face-Anti-Spoofing, minivision-ai), ban ONNX export
tu repo `yakhyo/face-anti-spoofing`, release `weights`. Giay phep Apache 2.0.
Chi tiet xac minh (input/output shape, chi so lop "mat that", nguon goc) xem
`.superpowers/sdd/task-3-model-report.md`.
