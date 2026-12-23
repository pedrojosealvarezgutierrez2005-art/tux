#!/usr/bin/env bash
# Downloads the model that goes inside the APK. Put it in model/ before building.
set -euo pipefail

dir="$(cd "$(dirname "$0")/.." && pwd)/model"
file="$dir/Qwen3-1.7B-Q4_K_M.gguf"
mkdir -p "$dir"

if [ -f "$file" ]; then
  echo "El modelo ya está en $file"
  exit 0
fi

echo "Bajando Qwen3 1.7B Q4_K_M (1,1 GB)…"
curl -L --fail -o "$file.part" \
  "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
mv "$file.part" "$file"
echo "Modelo listo en $file"
