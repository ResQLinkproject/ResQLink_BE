#!/bin/bash
# Ubuntu 24.04에 서버를 설치하거나 업데이트한다. 여러 번 실행해도 된다.
# deploy/push.sh가 서버에 복사해 실행한다.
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
systemctl enable -q mosquitto
# 바뀐 것이 있을 때만 다시 켜서, 배포할 때마다 장치 연결이 끊기지 않게 한다
if ! cmp -s mosquitto.acl /etc/mosquitto/resqlink.acl || ! cmp -s mosquitto.conf /etc/mosquitto/conf.d/resqlink.conf; then
	install -m 640 -g mosquitto mosquitto.acl /etc/mosquitto/resqlink.acl
	install -m 644 mosquitto.conf /etc/mosquitto/conf.d/resqlink.conf
	systemctl restart mosquitto
fi

[ -f /opt/resqlink/server.jar ] && cp /opt/resqlink/server.jar /opt/resqlink/server.previous.jar
install -m 644 server.jar /opt/resqlink/server.jar
install -m 755 add-device.sh /opt/resqlink/add-device.sh
install -m 755 set-solapi.sh /opt/resqlink/set-solapi.sh
install -m 644 resqlink-server.service /etc/systemd/system/resqlink-server.service
systemctl daemon-reload
systemctl enable -q resqlink-server
systemctl restart resqlink-server
for _ in $(seq 60); do
	curl -fs http://127.0.0.1:8091/actuator/health && echo && exit 0
	sleep 1
done
journalctl -u resqlink-server -n 40 --no-pager
if [ -f /opt/resqlink/server.previous.jar ]; then
	echo "새 버전이 켜지지 않아 이전 버전으로 되돌립니다."
	cp /opt/resqlink/server.previous.jar /opt/resqlink/server.jar
	systemctl restart resqlink-server
	for _ in $(seq 60); do
		curl -fs http://127.0.0.1:8091/actuator/health >/dev/null && echo "이전 버전으로 돌아왔습니다." && break
		sleep 1
	done
fi
exit 1
