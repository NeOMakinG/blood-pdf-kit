#!/usr/bin/env bash
# build_hermes.sh <lib> <entry.js> <out.js>: esbuild bundle for Hermes (no Node APIs), then hermesc is run on the Mac.
set -euo pipefail
sed "s#'LIB'#'$1'#" "$2" > entry.tmp.mjs
npx esbuild entry.tmp.mjs --bundle --format=iife --target=es2019 --platform=neutral --main-fields=module,main --outfile="$3" --log-level=warning
