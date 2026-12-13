#!/usr/bin/env bash
# Configura el dominio de Onda (p. ej. onda.thelym.space):
#  1) DNS dinámico: actualiza la IP al arrancar y cada 5 minutos (GoDaddy, Cloudflare o DuckDNS)
#  2) HTTPS automático con Caddy + Let's Encrypt (necesario para la app de Android y Windows)
# Uso (como root, después de deploy/install.sh):   sudo bash deploy/setup-domain.sh
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "Ejecuta este script como root (sudo)."; exit 1; }

SRC_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONF=/etc/onda-ddns.env
PORT=$(grep -E '^ONDA_PORT=' /etc/onda.env 2>/dev/null | cut -d= -f2 || true)
PORT=${PORT:-8800}
say() { printf '\n\033[1;35m==> %s\033[0m\n' "$*"; }
ask() { local p="$1" d="${2:-}" v; read -r -p "$p${d:+ [$d]}: " v; echo "${v:-$d}"; }

say "Dominio"
FQDN=$(ask "Dominio completo para Onda" "${ONDA_DOMAIN:-onda.thelym.space}")
RECORD=${FQDN%%.*}
DOMAIN=${FQDN#*.}

say "DNS dinámico (actualizar la IP pública automáticamente)"
echo "  1) GoDaddy      (necesita clave API; GoDaddy la limita a cuentas con 10+ dominios)"
echo "  2) DuckDNS      (gratis, recomendado: en GoDaddy creas un CNAME '$RECORD' -> tunombre.duckdns.org)"
echo "  3) Cloudflare   (si mueves los DNS de $DOMAIN a Cloudflare)"
echo "  4) Ninguno      (tu IP es fija o lo gestiona tu router)"
OPT=$(ask "Elige" "1")

case "$OPT" in
  1)
    echo "Crea la clave en https://developer.godaddy.com/keys (tipo «Production»)."
    KEY=$(ask "GoDaddy API Key"); read -r -s -p "GoDaddy API Secret: " SECRET; echo
    printf 'DDNS_PROVIDER=godaddy\nDDNS_DOMAIN=%s\nDDNS_RECORD=%s\nGODADDY_KEY=%s\nGODADDY_SECRET=%s\n' "$DOMAIN" "$RECORD" "$KEY" "$SECRET" > "$CONF" ;;
  2)
    echo "Regístrate en https://www.duckdns.org, crea un subdominio y copia tu token."
    SUB=$(ask "Subdominio DuckDNS (sin .duckdns.org)" "thelym-onda"); read -r -s -p "Token DuckDNS: " TOKEN; echo
    printf 'DDNS_PROVIDER=duckdns\nDDNS_DOMAIN=%s\nDDNS_RECORD=%s\nDUCKDNS_SUBDOMAIN=%s\nDUCKDNS_TOKEN=%s\n' "$DOMAIN" "$RECORD" "$SUB" "$TOKEN" > "$CONF"
    echo
    echo "  ➜ En GoDaddy (DNS de $DOMAIN) crea este registro una sola vez:"
    echo "       Tipo: CNAME   Nombre: $RECORD   Valor: $SUB.duckdns.org   TTL: 1 hora" ;;
  3)
    echo "Crea un token en Cloudflare con permiso «Zone.DNS: Edit» para $DOMAIN."
    read -r -s -p "Token de Cloudflare: " TOKEN; echo
    printf 'DDNS_PROVIDER=cloudflare\nDDNS_DOMAIN=%s\nDDNS_RECORD=%s\nCLOUDFLARE_TOKEN=%s\n' "$DOMAIN" "$RECORD" "$TOKEN" > "$CONF" ;;
  *) rm -f "$CONF" ;;
esac

if [ -f "$CONF" ]; then
  chmod 600 "$CONF"
  install -m 755 "$SRC_DIR/ddns.sh" /usr/local/bin/onda-ddns
  install -m 644 "$SRC_DIR/onda-ddns.service" /etc/systemd/system/onda-ddns.service
  install -m 644 "$SRC_DIR/onda-ddns.timer" /etc/systemd/system/onda-ddns.timer
  systemctl daemon-reload
  systemctl enable --now onda-ddns.timer >/dev/null
  say "Probando la actualización de DNS"
  /usr/local/bin/onda-ddns --force || echo "  (Revisa los datos y vuelve a ejecutar este script)"
fi

say "Instalando Caddy (HTTPS automático)"
if ! command -v caddy >/dev/null 2>&1; then
  apt-get install -y -qq debian-keyring debian-archive-keyring apt-transport-https curl gpg >/dev/null
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/gpg.key | gpg --dearmor --yes -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt > /etc/apt/sources.list.d/caddy-stable.list
  apt-get update -qq && apt-get install -y -qq caddy >/dev/null
fi
cat > /etc/caddy/Caddyfile <<CADDY
# Onda — HTTPS con certificado automático de Let's Encrypt
$FQDN {
	@comprimible not path /api/downloads/events
	encode @comprimible zstd gzip
	reverse_proxy 127.0.0.1:$PORT
}
CADDY
systemctl enable caddy >/dev/null
systemctl restart caddy

IP_LAN=$(hostname -I | awk '{print $1}')
IP_PUB=$(curl -4 -fsS --max-time 10 https://api.ipify.org || echo "?")
say "¡Casi listo! Falta un paso en tu router"
cat <<TXT
  Redirige estos puertos (TCP) a este servidor ($IP_LAN):
     80  -> $IP_LAN:80     (Let's Encrypt lo usa para crear el certificado)
     443 -> $IP_LAN:443    (la app)

  Tu IP pública ahora es: $IP_PUB
  Si en la página de tu router la «IP WAN» es distinta (p. ej. empieza por 100.64-100.127,
  10.x o 192.168.x), tu operador usa CGNAT y no podrás abrir puertos: pide IP pública a tu
  operador o usa Cloudflare Tunnel / Tailscale (ver README).

  Cuando el DNS apunte aquí y los puertos estén abiertos, abre:  https://$FQDN
  Estado del certificado:   journalctl -u caddy -f
  Estado del DNS dinámico:  journalctl -u onda-ddns
TXT
