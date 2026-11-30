#!/usr/bin/env bash
# Deploy mot ban len may chu demo. Xem docs/van-hanh-demo.md.
#
#   tools/deploy/deploy.sh v1.0.0                   deploy tag v1.0.0, web theo deploy/versions.env
#   tools/deploy/deploy.sh v1.0.0 --web-tag v1.2.0  ghi de ban web
#   tools/deploy/deploy.sh main-1a2b3c4 --keep-web  ban tu dong tu nhanh main (commit 1a2b3c4), giu web dang chay
#   tools/deploy/deploy.sh --web-tag main-5d6e7f8   chi doi ban web, giu backend dang chay
#   tools/deploy/deploy.sh --rollback               quay ve ban truoc do
#
# Ten ban backend la ten image: mot tag git (v1.0.0) hoac main-<sha> do release.yml build khi merge vao main.
#
# Toan bo than script nam trong main() va duoc goi o dong cuoi: bash doc het file
# truoc khi chay, nen `git checkout` doi chinh file nay giua chung cung khong sao.
set -euo pipefail

main() {
  SRP_HOME="${SRP_HOME:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
  cd "$SRP_HOME"

  local STATE=.deploy-state
  local SMOKE_URL="${SMOKE_URL:-http://127.0.0.1}"
  local SMOKE_TIMEOUT="${SMOKE_TIMEOUT:-300}"
  local tag="" web_override="" rollback=0 keep_web=0
  DA_DUNG_TOI=0

  while [ $# -gt 0 ]; do
    case "$1" in
      --rollback) rollback=1 ;;
      --web-tag)  shift; web_override="${1:?--web-tag can gia tri}" ;;
      --keep-web) keep_web=1 ;;
      -*)         chet "Tuy chon la: $1" ;;
      *)          tag="$1" ;;
    esac
    shift
  done

  # Hai repo (va hai runner) co the deploy cung luc: luot sau cho luot truoc xong roi moi doc trang thai.
  local doi=0
  until mkdir .deploy-lock 2>/dev/null; do
    [ "$doi" -lt 900 ] || chet "Cho khoa .deploy-lock qua 15 phut. Neu khong con luot deploy nao dang chay: rmdir $SRP_HOME/.deploy-lock"
    [ "$doi" != 0 ] || ghi "Dang co luot deploy khac, cho..."
    sleep 5; doi=$((doi + 5))
  done
  trap 'rmdir "$SRP_HOME/.deploy-lock" 2>/dev/null' EXIT

  # shellcheck disable=SC2034  # AT chi de nguoi doc file trang thai
  local CURRENT="""" CURRENT_WEB="" PREVIOUS="" PREVIOUS_WEB="" AT=""
  # shellcheck disable=SC1090
  [ -f "$STATE" ] && . "./$STATE"

  if [ "$rollback" = 1 ]; then
    [ -n "$PREVIOUS" ] || chet "Chua co ban truoc do de quay ve ($STATE trong)."
    tag="$PREVIOUS"; web_override="$PREVIOUS_WEB"
    ghi "Quay ve $tag (web $web_override)"
  fi
  # Chi doi web: giu ban backend dang chay.
  if [ -z "$tag" ] && [ -n "$web_override" ]; then
    [ -n "$CURRENT" ] || chet "Chua co ban backend nao dang chay de giu; hay deploy mot ban backend truoc."
    tag="$CURRENT"
  fi
  # Chi doi backend: giu ban web dang chay (lan dau chua co thi theo deploy/versions.env).
  if [ "$keep_web" = 1 ] && [ -z "$web_override" ] && [ -n "$CURRENT_WEB" ]; then web_override="$CURRENT_WEB"; fi
  [ -n "$tag" ] || chet "Cach dung: deploy.sh <ban> [--web-tag <tag> | --keep-web] | --web-tag <tag> | --rollback"

  kiem_truoc "$tag"
  sao_luu "$CURRENT"

  if chay "$tag" "$web_override"; then
    # Deploy lai dung ban dang chay thi giu nguyen PREVIOUS.
    if [ "$tag" != "$CURRENT" ] || [ "$WEB_TAG" != "$CURRENT_WEB" ]; then
      PREVIOUS="$CURRENT"; PREVIOUS_WEB="$CURRENT_WEB"
    fi
    ghi_trang_thai "$tag" "$WEB_TAG" "$PREVIOUS" "$PREVIOUS_WEB"
    ghi "XONG: dang chay $tag (web $WEB_TAG)"
    return 0
  fi

  ghi "HONG: ban $tag (web ${WEB_TAG:-?}) khong len duoc."
  if [ "$DA_DUNG_TOI" = 0 ]; then
    # Hong o buoc checkout / keo image: chua container nao bi thay. Chi tra lai cau hinh ve ban dang chay.
    if [ -n "$CURRENT" ]; then git checkout --quiet --detach "$(ref_cua "$CURRENT")" || true; fi
    ghi "Hong truoc khi khoi dong: ban dang chay ${CURRENT:-(chua co)} KHONG bi dung toi."
    return 1
  fi
  # Khong thu lai khi ban hong chinh la ban dang chay (cung tag, cung web).
  if [ -n "$CURRENT" ] && { [ "$CURRENT" != "$tag" ] || [ "${WEB_TAG:-}" != "$CURRENT_WEB" ]; }; then
    ghi "Tu quay ve $CURRENT (web $CURRENT_WEB)..."
    if chay "$CURRENT" "$CURRENT_WEB"; then
      ghi "Da quay ve $CURRENT. Ban $tag KHONG duoc dua len."
    else
      ghi "Quay ve $CURRENT cung hong. He thong dang KHONG chay dung — xem docker compose ps/logs."
    fi
  fi
  return 1
}

# Ten ban -> commit: tag git, hoac main-<sha> (ban tu dong build tu nhanh main).
ref_cua() {
  case "$1" in
    main-*) git rev-parse -q --verify "${1#main-}^{commit}" ;;
    *)      git rev-parse -q --verify "refs/tags/$1^{commit}" ;;
  esac
}

ghi()  { printf '[deploy %s] %s\n' "$(date '+%H:%M:%S')" "$*"; }
chet() { printf '[deploy] LOI: %s\n' "$*" >&2; exit 2; }

compose() {
  SRP_TAG="$SRP_TAG" WEB_TAG="$WEB_TAG" docker compose \
    -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.prod "$@"
}

kiem_truoc() {
  local tag="$1"
  docker compose version >/dev/null 2>&1 || chet "Khong co docker compose."
  [ -f .env.prod ] || chet "Thieu .env.prod (cp .env.prod.example .env.prod roi dien)."
  # Stack dev (project `srp`) dung chung ten container srp-* va cong 80/1883 voi ban demo.
  local la
  la=$(docker ps -a --format '{{.Names}} {{.Label "com.docker.compose.project"}}' | awk '
    $2 != "srp-demo" && $1 ~ /^srp-(postgres|mongo|redis|kafka|kafka-init|mosquitto|go2rtc|mailpit|nginx|api-gateway|ai-service|(identity|residence|access|billing|agent)-service)$/ {print $1}' \
    | tr '\n' ' ')
  [ -z "$la" ] || chet "Container cua stack khac dang giu ten srp-*: ${la}— tat stack dev truoc (docs/van-hanh-demo.md muc 1)."
  local trong_kb; trong_kb=$(df -Pk . | awk 'NR==2 {print $4}')
  [ "$trong_kb" -ge $((10 * 1024 * 1024)) ] || chet "Dia con duoi 10 GB trong."
  if ! git diff --quiet || ! git diff --cached --quiet; then
    chet "Thu muc $PWD co thay doi chua commit; khong checkout de len."
  fi
  git fetch --tags --quiet origin || ghi "Canh bao: khong fetch duoc origin, dung tag dang co san."
  ref_cua "$tag" >/dev/null || chet "Khong co ban $tag (phai la tag git hoac main-<sha> da co tren origin)."
}

# Sao luu Postgres + anh upload cua ban dang chay. Bo qua o lan cai dau (chua co container).
sao_luu() {
  local dang_chay="$1"
  if ! docker ps --format '{{.Names}}' | grep -qx srp-postgres; then
    ghi "Chua co srp-postgres dang chay -> bo qua sao luu."
    return 0
  fi
  local thu_muc
  thu_muc="backups/$(date '+%Y%m%d-%H%M%S')-${dang_chay:-chua-ro}"
  mkdir -p "$thu_muc"
  ghi "Sao luu vao $thu_muc"
  docker exec srp-postgres pg_dump -U srp_admin -d srp -Fc > "$thu_muc/srp.dump"
  docker run --rm -v srp-demo_residence_uploads:/d:ro -v "$PWD/$thu_muc":/b alpine:3 \
    tar czf /b/uploads.tgz -C /d .
  # Giu 5 ban gan nhat.
  find backups -mindepth 1 -maxdepth 1 -type d | sort -r | tail -n +6 | while read -r cu; do rm -rf "$cu"; done
}

# Checkout tag, keo image, khoi dong, smoke test. Tra ve 0 khi ban do chay dung.
chay() {
  local tag="$1" web_override="$2"
  ghi "Checkout $tag"
  git checkout --quiet --detach "$(ref_cua "$tag")" || return 1
  SRP_TAG="$tag"
  if [ -n "$web_override" ]; then
    WEB_TAG="$web_override"
  else
    WEB_TAG=$(sed -n 's/^WEB_TAG=//p' deploy/versions.env)
  fi
  [ -n "$WEB_TAG" ] || { ghi "deploy/versions.env khong co WEB_TAG"; return 1; }

  ghi "Keo image $SRP_TAG (web $WEB_TAG)"
  compose pull --quiet || return 1
  ghi "Khoi dong"
  DA_DUNG_TOI=1
  compose up -d --no-build --remove-orphans || return 1
  smoke
}

# Hoi lai moi 5 giay cho toi khi moi thu san sang hoac het SMOKE_TIMEOUT giay.
smoke() {
  local han=$(( $(date +%s) + SMOKE_TIMEOUT )) thieu=""
  while :; do
    thieu=""
    local svc
    for svc in identity residence access billing agent; do
      curl -fsS -m 5 "$SMOKE_URL/api/v1/$svc/actuator/health" 2>/dev/null | grep -q '"status":"UP"' \
        || thieu="$thieu $svc"
    done
    [ "$(docker inspect -f '{{.State.Health.Status}}' srp-api-gateway 2>/dev/null)" = healthy ] || thieu="$thieu gateway"
    [ "$(docker inspect -f '{{.State.Health.Status}}' srp-ai-service 2>/dev/null)" = healthy ] || thieu="$thieu ai"
    # Trang web that co <div id="root">; trang giu cho trong infra/nginx/html thi khong.
    curl -fsS -m 5 "$SMOKE_URL/" 2>/dev/null | grep -q 'id="root"' || thieu="$thieu web"

    if [ -z "$thieu" ]; then ghi "Smoke test: tat ca san sang."; return 0; fi
    if [ "$(date +%s)" -ge "$han" ]; then
      ghi "Smoke test het ${SMOKE_TIMEOUT}s, chua san sang:$thieu"
      compose ps
      return 1
    fi
    sleep 5
  done
}

ghi_trang_thai() {
  cat > .deploy-state <<EOF
CURRENT=$1
CURRENT_WEB=$2
PREVIOUS=$3
PREVIOUS_WEB=$4
AT=$(date '+%Y-%m-%dT%H:%M:%S%z')
EOF
}

main "$@"
