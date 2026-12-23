#!/usr/bin/env bash
# Crea una licencia firmada para Tux.
#
# Uso:
#   ./tools/firmar_licencia.sh correo@ejemplo.com 365 [idTelefono|*] [plan]
#
# Ejemplos:
#   ./tools/firmar_licencia.sh ana@ejemplo.com 365            # vale en cualquier telefono
#   ./tools/firmar_licencia.sh ana@ejemplo.com 365 1a2b3c4d5e6f7788
#
# La clave privada vive en keys/licencias_privada.pem y nunca se sube al repositorio.
set -euo pipefail
cd "$(dirname "$0")/.."

EMAIL="${1:?Falta el correo del cliente}"
DIAS="${2:-365}"
DEVICE="${3:-*}"
PLAN="${4:-personal}"

if [ ! -f keys/licencias_privada.pem ]; then
  echo "No existe keys/licencias_privada.pem. Sin esa clave no se pueden firmar licencias." >&2
  exit 1
fi

EXP=$(( $(date +%s) + DIAS * 86400 ))
PAYLOAD=$(printf '{"plan":"%s","email":"%s","exp":%d,"devices":["%s"]}' "$PLAN" "$EMAIL" "$EXP" "$DEVICE")
B64=$(printf '%s' "$PAYLOAD" | base64 -w0 | tr '+/' '-_' | tr -d '=')
SIG=$(printf '%s' "$B64" | openssl dgst -sha256 -sign keys/licencias_privada.pem | base64 -w0 | tr '+/' '-_' | tr -d '=')

printf 'TUX1.%s.%s\n' "$B64" "$SIG"
