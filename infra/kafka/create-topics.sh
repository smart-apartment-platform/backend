#!/bin/sh
# =============================================================================
# Tao 8 Kafka topic cua he thong — Muc 5.3 (Danh muc Kafka topic).
#
# Muc 5.4 (Cau hinh Kafka): 1 broker, 1 partition, replication factor 1.
# `auto.create.topics.enable=false` nen topic phai duoc tao tuong minh o day.
#
# Chay boi service one-shot `kafka-init` trong docker-compose.infra.yml.
# =============================================================================
set -eu

BOOTSTRAP="kafka:9092"
KAFKA_TOPICS="/opt/kafka/bin/kafka-topics.sh"

# Cho broker san sang (depends_on healthy da cho phan lon, day la lop bao ve them)
i=1
while [ "$i" -le 30 ]; do
    if "$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" --list >/dev/null 2>&1; then
        break
    fi
    echo "[kafka-init] cho Kafka san sang... ($i/30)"
    i=$((i + 1))
    sleep 2
done

if [ "$i" -gt 30 ]; then
    echo "[kafka-init] LOI: Kafka khong san sang sau 60s" >&2
    exit 1
fi

# Muc 5.3 — 10 topic (emergency.events: spec 2026-10-05 khan cap)
TOPICS="resident.events vehicle.events visitor.events apartment.events ai.recognition access.events security.alerts billing.events identity.events emergency.events"

for topic in $TOPICS; do
    "$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" \
        --create --if-not-exists \
        --topic "$topic" \
        --partitions 1 \
        --replication-factor 1
    echo "[kafka-init] OK: $topic"
done

echo "[kafka-init] Da tao xong 10 topic:"
"$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" --list
