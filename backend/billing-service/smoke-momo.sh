#!/usr/bin/env bash
# Smoke luong MoMo sandbox THAT — chay tay, khong vao CI. Can .env co MOMO_* that.
set -euo pipefail
GW=http://localhost:8080
TOKEN=$(curl -s -X POST $GW/api/v1/identity/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"test.admin","password":"TestSrp@2026"}' | jq -r .accessToken)
H=(-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json')

echo "1) sinh hoa don ky hien tai"
curl -s "${H[@]}" -X POST "$GW/api/v1/billing/invoices/generate?period=$(date +%Y-%m)" | jq .

echo "2) lay mot hoa don UNPAID"
INV=$(curl -s "${H[@]}" "$GW/api/v1/billing/invoices?size=50" | jq -r '.items[] | select(.status=="UNPAID") | .id' | head -1)
echo "invoice=$INV"

echo "3) tao yeu cau MoMo -> payUrl (mo trong trinh duyet de tra thu)"
curl -s "${H[@]}" -X POST "$GW/api/v1/billing/invoices/$INV/pay/momo" | jq -r .payUrl
echo "Mo payUrl, tra bang tai khoan test MoMo sandbox, roi trinh duyet quay ve /billing/return."
