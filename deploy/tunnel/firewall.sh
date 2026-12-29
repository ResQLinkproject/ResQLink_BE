#!/bin/sh
# 터널 계정은 앱 서버(8091)와 인터넷에만 닿는다. 집 안 기기와 다른 서비스에는 닿지 못한다.
set -eu
U=$(id -u resqlink-tunnel)
for ipt in iptables ip6tables; do
  $ipt -w -N RQ-TUN 2>/dev/null || true
  $ipt -w -F RQ-TUN; $ipt -w -A RQ-TUN -j REJECT
  $ipt -w -C OUTPUT -m owner --uid-owner "$U" -j RQ-TUN 2>/dev/null || $ipt -w -I OUTPUT 1 -m owner --uid-owner "$U" -j RQ-TUN
done
n=1; add() { iptables -w -I RQ-TUN $n "$@"; n=$((n + 1)); }
add -o lo -p tcp -d 127.0.0.1 --dport 8091 -j RETURN
add -o lo -j REJECT
for net in 0.0.0.0/8 127.0.0.0/8 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16 169.254.0.0/16 100.64.0.0/10 224.0.0.0/3; do add -d $net -j REJECT; done
add -p tcp -m multiport --dports 53,443,7844 -j RETURN
add -p udp -m multiport --dports 53,7844 -j RETURN
