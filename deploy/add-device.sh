#!/bin/bash
# 장치의 MQTT 계정을 만들고 비밀번호를 한 번만 보여준다: sudo /opt/resqlink/add-device.sh RQ-0001
set -euo pipefail
id=${1:-}
[[ $id =~ ^[A-Za-z0-9_-]{1,64}$ && $id != resqlink-server ]] || { echo "장치 번호를 확인하세요."; exit 1; }
password=$(openssl rand -hex 16)
printf '%s\n%s\n' "$password" "$password" | mosquitto_passwd /etc/mosquitto/resqlink.passwd "$id" >/dev/null
chown root:mosquitto /etc/mosquitto/resqlink.passwd
chmod 640 /etc/mosquitto/resqlink.passwd
systemctl reload mosquitto
echo "$id $password"
