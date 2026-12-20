#!/bin/sh
# Build the standard JAR (detailed outlines) and the lite variant
# (compressed outlines for phones with small JAR/heap limits).
set -e
cd "$(dirname "$0")/.."
cmake -S . -B build-cmake -DDSAT2ME_BASE_URL="${DSAT2ME_BASE_URL:-http://192.168.18.133:8080/tiles/}" >/dev/null
cmake --build build-cmake
# lite: same JAR with the compressed outlines swapped in
cp dist/dsat2me.jar dist/dsat2me-lite.jar
cd res
zip -q ../dist/dsat2me-lite.jar outlines-lite.bin
cd ..
python3 - <<'PY'
import zipfile, shutil
src='dist/dsat2me-lite.jar'; tmp='dist/.lite-tmp.jar'
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(tmp,'w',zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data=zin.read(item.filename)
        if item.filename=='outlines.bin':
            continue
        if item.filename=='outlines-lite.bin':
            item.filename='outlines.bin'
        zout.writestr(item, data)
shutil.move(tmp, src)
PY
ls -la dist/
