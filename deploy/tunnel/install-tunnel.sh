#!/bin/bash
# Cloudflare 터널을 처음 한 번 만든다.
# 먼저 일반 사용자로 `cloudflared tunnel login`을 하고, 같은 사용자로 실행: bash install-tunnel.sh resqlink.ye-jun.kr
set -euo pipefail
cd "$(dirname "$0")"
host=${1:?주소가 필요합니다}
cert=$HOME/.cloudflared/cert.pem
[ -s "$cert" ] || { echo "먼저 cloudflared tunnel login을 하세요."; exit 1; }
# 끝나면(실패해도) 도메인을 바꿀 수 있는 인증 파일을 지운다
trap 'rm -f "$cert"' EXIT

id resqlink-tunnel >/dev/null 2>&1 || sudo useradd --system --no-create-home --shell /usr/sbin/nologin resqlink-tunnel
sudo install -d -m 750 -g resqlink-tunnel /etc/resqlink-tunnel
if ! sudo test -f /etc/resqlink-tunnel/credentials.json; then
	tmp=$(mktemp -d)
	cloudflared tunnel create --credentials-file "$tmp/credentials.json" resqlink
	sudo install -m 640 -g resqlink-tunnel "$tmp/credentials.json" /etc/resqlink-tunnel/credentials.json
	rm -r "$tmp"
fi
id=$(sudo python3 -c 'import json; print(json.load(open("/etc/resqlink-tunnel/credentials.json"))["TunnelID"])')
printf 'nameserver 1.1.1.1\nnameserver 1.0.0.1\n' | sudo tee /etc/resqlink-tunnel/resolv.conf >/dev/null
sudo tee /etc/resqlink-tunnel/config.yml >/dev/null <<YML
tunnel: $id
credentials-file: /etc/resqlink-tunnel/credentials.json
no-autoupdate: true
ingress:
  - hostname: $host
    service: http://127.0.0.1:8091
  - service: http_status:404
YML
sudo install -m 755 firewall.sh /etc/resqlink-tunnel/firewall.sh
sudo install -m 644 resqlink-tunnel.service /etc/systemd/system/resqlink-tunnel.service
# 같은 이름의 DNS가 이미 있으면 덮어쓰지 않고 멈춘다
cloudflared tunnel route dns "$id" "$host"
sudo systemctl daemon-reload
sudo systemctl enable -q resqlink-tunnel
sudo systemctl restart resqlink-tunnel
sleep 5
systemctl is-active resqlink-tunnel
