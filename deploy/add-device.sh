#!/bin/bash
# 장치의 MQTT 계정을 만들고, 펌웨어에 넣을 값 세 개를 보여준다. 비밀번호는 다시 볼 수 없다: sudo /opt/resqlink/add-device.sh RQ-0001
set -euo pipefail
id=${1:-}
[[ $id =~ ^[A-Za-z0-9_-]{1,64}$ && $id != resqlink-server ]] || { echo "장치 번호를 확인하세요."; exit 1; }
password=$(openssl rand -hex 16)
printf '%s\n%s\n' "$password" "$password" | mosquitto_passwd /etc/mosquitto/resqlink.passwd "$id" >/dev/null
chown root:mosquitto /etc/mosquitto/resqlink.passwd
chmod 640 /etc/mosquitto/resqlink.passwd
systemctl reload mosquitto
secret=$(sed -n 's/^RESQLINK_DEVICE_SECRET=//p' /etc/resqlink/server.env)
[ -n "$secret" ] || { echo "RESQLINK_DEVICE_SECRET이 없습니다. install.sh를 먼저 실행하세요."; exit 1; }
# 키가 명령 인자로 보이지 않게 환경 변수로 넘긴다. 서버의 PairingCodes와 같은 계산
code=$(SECRET=$secret ID=$id python3 -c 'import hashlib,hmac,os; print(hmac.new(os.environ["SECRET"].encode(), ("pair:" + os.environ["ID"]).encode(), hashlib.sha256).hexdigest()[:16])')
echo "deviceId=$id"
echo "mqttPassword=$password"
echo "pairingCode=$code"
