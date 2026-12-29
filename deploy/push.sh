#!/bin/bash
# 시험, 빌드, 배포, 확인을 한 번에 한다: bash deploy/push.sh <SSH 이름>
set -euo pipefail
cd "$(dirname "$0")/.."
host=${1:?SSH 이름이 필요합니다}
url=https://resqlink.ye-jun.kr
git status --short
./gradlew test bootJar --console=plain -q
cp build/libs/resqlink-server-0.1.0.jar deploy/server.jar
want=$(sha256sum < deploy/server.jar | cut -c1-64)

dir=$(ssh "$host" 'mktemp -d')
trap 'ssh "$host" "rm -r \"$dir\""' EXIT
scp -q deploy/*.sh deploy/*.service deploy/mosquitto.* deploy/server.jar "$host:$dir/"
ssh "$host" "sudo bash $dir/install.sh"

[ "$(ssh "$host" 'sha256sum < /opt/resqlink/server.jar | cut -c1-64')" = "$want" ] || { echo "서버의 파일이 방금 만든 것과 다릅니다."; exit 1; }
curl -fsS --retry 5 --retry-all-errors -m 15 "$url/actuator/health" && echo
echo "배포 완료"
