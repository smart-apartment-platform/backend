#!/usr/bin/env bash
# Khoi phuc mot ban sao luu do deploy.sh tao. GHI DE du lieu hien tai.
#
#   tools/deploy/restore.sh backups/20261201-093000-v1.0.0
#
# Sau khi khoi phuc, chay tools/deploy/deploy.sh <tag cua ban sao luu> de dich vu len lai.
set -euo pipefail

SRP_HOME="${SRP_HOME:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
cd "$SRP_HOME"

thu_muc="${1:?Cach dung: restore.sh <thu muc sao luu>}"
thu_muc="${thu_muc%/}"
[ -f "$thu_muc/srp.dump" ] || { echo "Khong thay $thu_muc/srp.dump" >&2; exit 2; }
[ -f "$thu_muc/uploads.tgz" ] || { echo "Khong thay $thu_muc/uploads.tgz" >&2; exit 2; }

echo "Sap GHI DE database srp va anh upload bang ban sao luu: $thu_muc"
printf 'Go "khoi phuc" de tiep tuc: '
read -r tra_loi
[ "$tra_loi" = "khoi phuc" ] || { echo "Da huy."; exit 1; }

echo "Dung cac dich vu ung dung (giu ha tang)..."
docker stop srp-nginx srp-api-gateway srp-identity-service srp-residence-service \
  srp-access-service srp-billing-service srp-agent-service srp-ai-service >/dev/null

echo "Khoi phuc Postgres..."
docker exec -i srp-postgres pg_restore -U srp_admin -d srp --clean --if-exists < "$thu_muc/srp.dump"

echo "Khoi phuc anh upload..."
docker run --rm -v srp-demo_residence_uploads:/d -v "$PWD/$thu_muc":/b:ro alpine:3 \
  sh -c 'find /d -mindepth 1 -delete && tar xzf /b/uploads.tgz -C /d'

echo "Xong. Chay tools/deploy/deploy.sh <tag> de dich vu len lai."
