#!/bin/bash
# SOLAPI 키를 화면에 보이지 않게 입력받아 저장하고, 실제 발송을 켠다: sudo /opt/resqlink/set-solapi.sh
# 다시 끄기(로그만 남기기): sudo /opt/resqlink/set-solapi.sh off
set -euo pipefail
env=${RESQLINK_ENV_FILE:-/etc/resqlink/server.env}

save() { # 기존 SOLAPI 설정 줄을 빼고 표준 입력의 줄을 붙인다. 소유자와 권한은 그대로 둔다
	local tmp
	tmp=$(mktemp)
	chmod 600 "$tmp"
	grep -vE "$1" "$env" > "$tmp" || true
	cat >> "$tmp"
	cat "$tmp" > "$env"
	rm "$tmp"
}

if [ "${1:-}" = off ]; then
	echo "RESQLINK_NOTIFY_MODE=log" | save '^RESQLINK_NOTIFY_MODE='
else
	read -rsp "API Key (화면에 안 보임): " key; echo
	read -rsp "API Secret (화면에 안 보임): " secret; echo
	read -rp "발신번호 (숫자만): " from
	from=${from//-/}
	[[ $key =~ ^[A-Za-z0-9]+$ && $secret =~ ^[A-Za-z0-9]+$ && $from =~ ^[0-9]{8,11}$ ]] || { echo "입력한 값을 확인해 주세요. 저장하지 않았습니다."; exit 1; }
	# 메시지를 보내지 않고 잔액 조회로 키가 맞는지만 확인한다
	KEY=$key SECRET=$secret python3 - <<'PY' || { echo "저장하지 않았습니다."; exit 1; }
import datetime, hashlib, hmac, json, os, secrets, sys, urllib.error, urllib.request
date = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
salt = secrets.token_hex(16)
sign = hmac.new(os.environ["SECRET"].encode(), (date + salt).encode(), hashlib.sha256).hexdigest()
request = urllib.request.Request("https://api.solapi.com/cash/v1/balance", headers={
    "Authorization": f"HMAC-SHA256 apiKey={os.environ['KEY']}, date={date}, salt={salt}, signature={sign}"})
try:
    body = json.load(urllib.request.urlopen(request, timeout=15))
    print(f"키 확인됨. 잔액 {body.get('balance')}원, 포인트 {body.get('point')}")
except urllib.error.HTTPError as e:
    try:
        code = json.load(e).get("errorCode")
    except ValueError:
        code = ""
    sys.exit(f"SOLAPI가 키를 거절했습니다: {e.code} {code}")
except OSError as e:
    sys.exit(f"SOLAPI에 연결하지 못했습니다: {e}")
PY
	save '^RESQLINK_(NOTIFY_MODE|SOLAPI_[A-Z]+)=' <<ENV
RESQLINK_NOTIFY_MODE=solapi
RESQLINK_SOLAPI_KEY=$key
RESQLINK_SOLAPI_SECRET=$secret
RESQLINK_SOLAPI_FROM=$from
ENV
fi
[ -n "${RESQLINK_ENV_FILE:-}" ] && exit 0
systemctl restart resqlink-server
for _ in $(seq 60); do
	curl -fs http://127.0.0.1:8091/actuator/health >/dev/null && echo "저장하고 서버를 다시 켰습니다." && exit 0
	sleep 1
done
echo "서버가 켜지지 않습니다. journalctl -u resqlink-server -n 50 으로 확인하세요."
exit 1
