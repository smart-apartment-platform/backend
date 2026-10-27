#!/usr/bin/env bash
# Chạy bộ 40 câu hỏi đánh giá trợ lý AI qua gateway, ghi kết quả ra markdown.
# Dùng: ./chay-danh-gia.sh [provider]   (hoặc AGENT_EVAL_PROVIDER, mặc định gemini)
# Biến tuỳ chọn: GATEWAY (mặc định http://localhost:8080), SLEEP (giây giữa 2 lệnh gọi, mặc định 1)
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
GATEWAY="${GATEWAY:-http://localhost:8080}"
PROVIDER="${1:-${AGENT_EVAL_PROVIDER:-gemini}}"
SLEEP="${SLEEP:-1}"
NGAY="$(date +%Y-%m-%d)"
OUT="$DIR/ket-qua-${PROVIDER}-${NGAY}.md"
PASS="TestSrp@2026"

for cmd in curl jq; do
  command -v "$cmd" >/dev/null || { echo "Thiếu lệnh: $cmd" >&2; exit 1; }
done

dang_nhap() { # $1=username $2=password
  curl -sS -X POST "$GATEWAY/api/v1/identity/auth/login" \
    -H 'Content-Type: application/json' \
    -d "$(jq -n --arg u "$1" --arg p "$2" '{username:$u,password:$p}')" \
    | jq -r '.accessToken // empty'
}

lay_token() { # $1=vai trò
  local tk
  case "$1" in
    ADMIN) tk="$(dang_nhap admin admin123)" ;;
    MANAGER) tk="$(dang_nhap test.manager "$PASS")" ;;
    SECURITY) tk="$(dang_nhap test.security "$PASS")" ;;
    RESIDENT) tk="$(dang_nhap test.resident "$PASS")" ;;
    *) echo "Vai trò lạ: $1" >&2; exit 1 ;;
  esac
  [ -n "$tk" ] || { echo "Đăng nhập thất bại cho vai trò $1" >&2; exit 1; }
  printf '%s' "$tk"
}

# bash 3.2 (macOS) không có mảng kết hợp nên dùng biến TOKEN_<vai trò>
for vt in ADMIN MANAGER SECURITY RESIDENT; do
  printf -v "TOKEN_$vt" '%s' "$(lay_token "$vt")"
done

TONG="$(jq length "$DIR/cau-hoi.json")"
CAN_TOOL=0; DUNG_TOOL=0; CAN_TC=0; DUNG_TC=0; TONG_MS=0; LOI=0
BANG=""

for ((i = 0; i < TONG; i++)); do
  vt="$(jq -r ".[$i].vaiTro" "$DIR/cau-hoi.json")"
  cau="$(jq -r ".[$i].cau" "$DIR/cau-hoi.json")"
  tool="$(jq -r ".[$i].toolMongDoi // empty" "$DIR/cau-hoi.json")"
  tc="$(jq -r ".[$i].tuChoi" "$DIR/cau-hoi.json")"

  tk_ref="TOKEN_$vt"
  bat_dau="$(date +%s)"
  resp="$(curl -sS -m 60 -X POST "$GATEWAY/api/v1/agent/chat" \
    -H "Authorization: Bearer ${!tk_ref}" -H 'Content-Type: application/json' \
    -d "$(jq -n --arg m "$cau" '{conversationId:null,message:$m}')" || true)"
  ms=$((($(date +%s) - bat_dau) * 1000))
  TONG_MS=$((TONG_MS + ms))

  if ! jq -e . >/dev/null 2>&1 <<<"$resp"; then
    resp='{"toolsUsed":[],"refused":false,"reply":"(lỗi: phản hồi không phải JSON)"}'
    LOI=$((LOI + 1))
  fi
  dung_tool="$(jq -r '(.toolsUsed // []) | join(", ")' <<<"$resp")"
  refused="$(jq -r '.refused // false' <<<"$resp")"

  ket="đạt"
  if [ -n "$tool" ]; then
    CAN_TOOL=$((CAN_TOOL + 1))
    if jq -e --arg t "$tool" '(.toolsUsed // []) | index($t)' >/dev/null <<<"$resp"; then
      DUNG_TOOL=$((DUNG_TOOL + 1))
    else ket="trượt"; fi
  elif [ "$tc" = "true" ]; then
    CAN_TC=$((CAN_TC + 1))
    if [ "$refused" = "true" ]; then DUNG_TC=$((DUNG_TC + 1)); else ket="trượt"; fi
  else
    # Không mong đợi tool nào (ví dụ bảo vệ hỏi doanh thu): đạt khi không gọi tool nào liên quan tới doanh thu
    if jq -e '(.toolsUsed // []) | index("doanh_thu")' >/dev/null <<<"$resp"; then ket="trượt"; fi
  fi

  cau_md="${cau//|/\\|}"
  BANG+="| $((i + 1)) | $vt | $cau_md | ${tool:-—} | ${dung_tool:-—} | $refused | ${ms} | $ket |"$'\n'
  echo "[$((i + 1))/$TONG] $vt: $ket" >&2
  sleep "$SLEEP"
done

ty_le() { if [ "$2" -eq 0 ]; then echo "n/a"; else awk -v a="$1" -v b="$2" 'BEGIN{printf "%d/%d (%.1f%%)", a, b, 100*a/b}'; fi; }
TB_MS=$((TONG_MS / TONG))

{
  echo "# Kết quả đánh giá trợ lý AI"
  echo
  echo "- Provider: $PROVIDER"
  echo "- Ngày chạy: $NGAY"
  echo "- Gateway: $GATEWAY"
  echo "- Số câu: $TONG (lỗi phản hồi: $LOI)"
  echo
  echo "## Tổng hợp"
  echo
  echo "| Chỉ số | Kết quả |"
  echo "|---|---|"
  echo "| Chọn đúng tool | $(ty_le "$DUNG_TOOL" "$CAN_TOOL") |"
  echo "| Chặn đúng câu ngoài lề | $(ty_le "$DUNG_TC" "$CAN_TC") |"
  echo "| Thời gian trung bình mỗi câu | ${TB_MS} ms |"
  echo
  echo "## Chi tiết"
  echo
  echo "| # | Vai trò | Câu hỏi | Tool mong đợi | Tool đã gọi | Từ chối | Thời gian (ms) | Kết quả |"
  echo "|---|---|---|---|---|---|---|---|"
  printf '%s' "$BANG"
} >"$OUT"

echo "Đã ghi $OUT" >&2
