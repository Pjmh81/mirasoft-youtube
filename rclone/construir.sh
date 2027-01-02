#!/bin/bash
# RClone oficial + TeraBox, para las apps MiraSoft. Uso: rclone/construir.sh v1.77.0  →  salida-rclone/
set -e
V=${1:?version}; REV=2        # subir REV si cambia rclone/terabox
RAIZ=$(cd "$(dirname "$0")/.." && pwd); SRC=${SRC:-$(mktemp -d)/src}; OUT=$RAIZ/salida-rclone
[ -d "$SRC" ] || git clone -q --depth 1 -b "$V" https://github.com/rclone/rclone "$SRC"
rm -rf "$OUT"; mkdir -p "$OUT"; cd "$SRC"; mkdir -p backend/terabox msb; cp -r "$RAIZ"/rclone/terabox/* backend/terabox/
cat > msb/main.go <<'G'
package main

import (
	_ "github.com/rclone/rclone/backend/all"
	_ "github.com/rclone/rclone/backend/terabox"
	"github.com/rclone/rclone/cmd"
	_ "github.com/rclone/rclone/cmd/all"
	_ "github.com/rclone/rclone/lib/plugin"
)

func main() { cmd.Main() }
G
export CGO_ENABLED=0 GOTOOLCHAIN=${GOTOOLCHAIN:-auto} GOFLAGS=-mod=mod
L="-s -w -X github.com/rclone/rclone/fs.Version=$V"
# 64 bits: como programa de Android (PIE), para que lo pueda abrir el cargador del sistema. 32 bits: estático.
GOOS=android GOARCH=arm64 go build -trimpath -ldflags "$L" -o "$OUT/rclone-arm64-v8a" ./msb
GOOS=linux GOARCH=arm GOARM=7 go build -trimpath -ldflags "$L" -o "$OUT/rclone-armeabi-v7a" ./msb
# PC, para MiraSoft Drive. En Windows, «cmount» permite mostrar la nube como una unidad de disco.
GOOS=windows GOARCH=amd64 go build -trimpath -tags cmount -ldflags "$L" -o "$OUT/rclone-windows-amd64" ./msb
GOOS=linux GOARCH=amd64 go build -trimpath -ldflags "$L" -o "$OUT/rclone-linux-amd64" ./msb
python3 - "$OUT" "$V" "$REV" <<'P'
import sys,json,hashlib,gzip,shutil,os
o,v,r=sys.argv[1:]; d={"version":v.lstrip("v"),"rev":int(r)}
for a in("arm64-v8a","armeabi-v7a","windows-amd64","linux-amd64"):
    f=f"{o}/rclone-{a}"; b=open(f,"rb").read(); n=f"rclone-{v.lstrip('v')}-{r}-{a}.gz"
    with open(f"{o}/{n}","wb") as g, gzip.GzipFile(fileobj=g,mode="wb",mtime=0,filename="") as z: z.write(b)
    d[a]={"file":n,"sha256":hashlib.sha256(b).hexdigest(),"size":len(b)}; os.remove(f)
json.dump(d,open(f"{o}/rclone.json","w"),indent=1); print(json.dumps(d,indent=1))
P
