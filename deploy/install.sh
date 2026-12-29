#!/bin/bash
# Ubuntu 24.04에 서버를 설치하거나 업데이트한다. 여러 번 실행해도 된다.
# 사용: server.jar와 이 폴더를 서버에 복사한 뒤 sudo ./install.sh
set -euo pipefail
cd "$(dirname "$0")"
# 이 서버의 다른 서비스가 자동으로 재시작되지 않게 한다
export DEBIAN_FRONTEND=noninteractive NEEDRESTART_SUSPEND=1
command -v java >/dev/null && command -v mosquitto >/dev/null ||
	apt-get install -y --no-install-recommends openjdk-21-jre-headless mosquitto

id resqlink >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin resqlink
install -d -m 755 /opt/resqlink
install -d -m 750 -g resqlink /etc/resqlink

if [ ! -f /etc/resqlink/server.env ]; then
	db=$(openssl rand -hex 24) mqtt=$(openssl rand -hex 24)
	sudo -u postgres psql -qv ON_ERROR_STOP=1 <<SQL
create role resqlink login password '$db';
create database resqlink owner resqlink;
SQL
	umask 077
	cat > /etc/resqlink/server.env.tmp <<ENV
RESQLINK_DB_URL=jdbc:postgresql://127.0.0.1:5432/resqlink
RESQLINK_DB_USER=resqlink
RESQLINK_DB_PASSWORD=$db
RESQLINK_JWT_SECRET=$(openssl rand -hex 32)
RESQLINK_MQTT_USER=resqlink-server
RESQLINK_MQTT_PASSWORD=$mqtt
RESQLINK_NOTIFY_MODE=log
ENV
	echo "resqlink-server:$mqtt" > /etc/mosquitto/resqlink.passwd
	mosquitto_passwd -U /etc/mosquitto/resqlink.passwd
	umask 022
	chown root:resqlink /etc/resqlink/server.env.tmp
	chmod 640 /etc/resqlink/server.env.tmp
	mv /etc/resqlink/server.env.tmp /etc/resqlink/server.env
fi
grep -q ^RESQLINK_DEVICE_SECRET= /etc/resqlink/server.env ||
	echo "RESQLINK_DEVICE_SECRET=$(openssl rand -hex 32)" >> /etc/resqlink/server.env
chown root:mosquitto /etc/mosquitto/resqlink.passwd
chmod 640 /etc/mosquitto/resqlink.passwd
install -m 640 -g mosquitto mosquitto.acl /etc/mosquitto/resqlink.acl
install -m 644 mosquitto.conf /etc/mosquitto/conf.d/resqlink.conf
systemctl enable -q mosquitto
systemctl restart mosquitto

[ -f /opt/resqlink/server.jar ] && cp /opt/resqlink/server.jar /opt/resqlink/server.previous.jar
install -m 644 server.jar /opt/resqlink/server.jar
install -m 755 add-device.sh /opt/resqlink/add-device.sh
install -m 644 resqlink-server.service /etc/systemd/system/resqlink-server.service
systemctl daemon-reload
systemctl enable -q resqlink-server
systemctl restart resqlink-server
for _ in $(seq 60); do
	curl -fs http://127.0.0.1:8091/actuator/health && echo && exit 0
	sleep 1
done
journalctl -u resqlink-server -n 40 --no-pager
exit 1
