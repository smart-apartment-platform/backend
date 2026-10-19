#!/bin/sh
# Sinh file mat khau tu bien moi truong moi lan khoi dong (DEV ONLY), roi chay broker.
set -e
mosquitto_passwd -b -c /tmp/passwd srp-access "${MQTT_ACCESS_PASSWORD:?thieu MQTT_ACCESS_PASSWORD}"
mosquitto_passwd -b /tmp/passwd srp-door "${MQTT_DOOR_PASSWORD:?thieu MQTT_DOOR_PASSWORD}"
chown mosquitto:mosquitto /tmp/passwd
chmod 0700 /tmp/passwd
# ACL mount read-only voi quyen 644 -> mosquitto canh bao "world readable"; chep ra /tmp va siet quyen.
cp /mosquitto/config/acl /tmp/acl
chown mosquitto:mosquitto /tmp/acl
chmod 0700 /tmp/acl
exec mosquitto -c /mosquitto/config/mosquitto.conf
