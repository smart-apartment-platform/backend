#!/usr/bin/env bash
# Camera gia: lap mot anh hoac video thanh luong RTSP H.264 tai rtsp://localhost:8554/<ten>.
#
#   tools/camera-gia/phat.sh <anh-hoac-video> [ten-luong]     (mac dinh ten-luong = cam1)
#
# Can MediaMTX dang chay:
#   docker compose -f docker-compose.infra.yml --profile camera-gia up -d mediamtx
# Dung ffmpeg trong container (khong can cai ffmpeg tren may), noi vao mang srp-net
# va day luong toi mediamtx:8554; MediaMTX publish 8554 ra host nen doc duoc o localhost.
# Ctrl+C de dung.
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Cach dung: $0 <anh-hoac-video> [ten-luong]" >&2
  exit 1
fi

NGUON="$1"
TEN="${2:-cam1}"
ANH_FFMPEG="${ANH_FFMPEG:-jrottenberg/ffmpeg:6.1-alpine}"
MANG="${MANG_DOCKER:-srp-net}"

if [[ ! -f "$NGUON" ]]; then
  echo "Khong thay file: $NGUON" >&2
  exit 1
fi
THU_MUC="$(cd "$(dirname "$NGUON")" && pwd)"
FILE="$(basename "$NGUON")"

# Anh: lap vo han 10 khung/giay. Video: lap vo han, toc do that (-re), bo tieng.
case "$(printf %s "$FILE" | tr "[:upper:]" "[:lower:]")" in
  *.jpg|*.jpeg|*.png|*.bmp) DAU_VAO=(-re -loop 1 -framerate 10 -i "/in/$FILE") ;;
  *)                        DAU_VAO=(-re -stream_loop -1 -i "/in/$FILE" -an) ;;
esac

echo "Phat $NGUON -> rtsp://localhost:8554/$TEN (trong mang Docker: rtsp://mediamtx:8554/$TEN)"
# --init: Ctrl+C toi duoc ffmpeg va container tu xoa.
exec docker run --rm --init --name "camera-gia-$TEN" --network "$MANG" \
  -v "$THU_MUC":/in:ro "$ANH_FFMPEG" \
  -hide_banner -loglevel warning "${DAU_VAO[@]}" \
  -vf "scale=trunc(iw/2)*2:trunc(ih/2)*2" -c:v libx264 -preset veryfast -tune zerolatency \
  -pix_fmt yuv420p -g 20 -f rtsp -rtsp_transport tcp "rtsp://mediamtx:8554/$TEN"
