#!/usr/bin/env bash
# Actualiza el registro DNS de Onda con la IP pública actual (DNS dinámico).
# Lo ejecuta el temporizador onda-ddns.timer al arrancar el servidor y cada 5 minutos.
# Configuración en /etc/onda-ddns.env (ver deploy/setup-domain.sh).
set -uo pipefail

CONF=${ONDA_DDNS_CONF:-/etc/onda-ddns.env}
STATE=${ONDA_DDNS_STATE:-/var/lib/onda/ddns-last-ip}
[ -f "$CONF" ] || { echo "Falta $CONF"; exit 1; }
# shellcheck disable=SC1090
. "$CONF"

PROVIDER=${DDNS_PROVIDER:-godaddy}
DOMAIN=${DDNS_DOMAIN:-thelym.space}
RECORD=${DDNS_RECORD:-onda}
FQDN="$RECORD.$DOMAIN"
TTL=${DDNS_TTL:-600}

public_ip() {
  local ip
  for url in https://api.ipify.org https://ipv4.icanhazip.com https://ifconfig.me/ip; do
    ip=$(curl -4 -fsS --max-time 10 "$url" 2>/dev/null | tr -d '[:space:]')
    if [[ $ip =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then echo "$ip"; return 0; fi
  done
  return 1
}

IP=$(public_ip) || { echo "No se pudo obtener la IP pública (¿sin internet?)"; exit 1; }
LAST=$(cat "$STATE" 2>/dev/null || true)

if [ "$IP" = "$LAST" ] && [ "${1:-}" != "--force" ]; then
  exit 0  # Sin cambios
fi

update_godaddy() {
  local auth="Authorization: sso-key ${GODADDY_KEY}:${GODADDY_SECRET}"
  local url="https://api.godaddy.com/v1/domains/$DOMAIN/records/A/$RECORD"
  local code body
  body=$(curl -sS --max-time 20 -w '\n%{http_code}' -X PUT "$url" -H "$auth" -H 'Content-Type: application/json' \
    -d "[{\"data\":\"$IP\",\"ttl\":$TTL}]")
  code=$(tail -n1 <<<"$body")
  if [ "$code" = "200" ]; then return 0; fi
  echo "GoDaddy respondió $code: $(head -n -1 <<<"$body")"
  if [ "$code" = "401" ]; then
    echo "La clave o el secreto de GoDaddy no son correctos (¿creaste la clave de tipo «Production»?)."
  elif [ "$code" = "403" ]; then
    echo "GoDaddy solo permite usar su API a cuentas con 10 o más dominios (o Discount Domain Club)."
    echo "Solución sencilla: usa DuckDNS + un registro CNAME en GoDaddy (ver README, sección Dominio)."
  fi
  return 1
}

update_cloudflare() {
  local api=https://api.cloudflare.com/client/v4 auth="Authorization: Bearer ${CLOUDFLARE_TOKEN}"
  local zone rec
  zone=$(curl -fsS "$api/zones?name=$DOMAIN" -H "$auth" | python3 -c 'import sys,json; r=json.load(sys.stdin)["result"]; print(r[0]["id"] if r else "")')
  [ -n "$zone" ] || { echo "Cloudflare: no encuentro la zona $DOMAIN"; return 1; }
  rec=$(curl -fsS "$api/zones/$zone/dns_records?type=A&name=$FQDN" -H "$auth" | python3 -c 'import sys,json; r=json.load(sys.stdin)["result"]; print(r[0]["id"] if r else "")')
  local data="{\"type\":\"A\",\"name\":\"$FQDN\",\"content\":\"$IP\",\"ttl\":120,\"proxied\":false}"
  if [ -n "$rec" ]; then
    curl -fsS -X PUT "$api/zones/$zone/dns_records/$rec" -H "$auth" -H 'Content-Type: application/json' -d "$data" >/dev/null
  else
    curl -fsS -X POST "$api/zones/$zone/dns_records" -H "$auth" -H 'Content-Type: application/json' -d "$data" >/dev/null
  fi
}

update_duckdns() {
  local res
  res=$(curl -fsS --max-time 20 "https://www.duckdns.org/update?domains=${DUCKDNS_SUBDOMAIN}&token=${DUCKDNS_TOKEN}&ip=$IP")
  [ "$res" = "OK" ] || { echo "DuckDNS respondió: $res"; return 1; }
}

case "$PROVIDER" in
  godaddy) update_godaddy ;;
  cloudflare) update_cloudflare ;;
  duckdns) update_duckdns ;;
  *) echo "Proveedor desconocido: $PROVIDER"; exit 1 ;;
esac
rc=$?

if [ $rc -eq 0 ]; then
  mkdir -p "$(dirname "$STATE")"
  echo "$IP" > "$STATE"
  echo "DNS actualizado: $FQDN -> $IP ($PROVIDER)"
else
  echo "No se pudo actualizar el DNS de $FQDN"
  exit 1
fi
