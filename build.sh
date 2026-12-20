#!/bin/sh
# Build without CMake (fallback). With CMake: cmake -S . -B build-cmake && cmake --build build-cmake
set -e
cd "$(dirname "$0")"
rm -rf build dist
mkdir -p build/stubs build/classes dist
echo "== MIDP stubs (compile only) =="
find toolkit/stubs -name '*.java' > build/stubs.txt
javac -source 7 -target 7 -d build/stubs @build/stubs.txt 2>/dev/null
echo "== app =="
find src -name '*.java' > build/src.txt
VERSION=$(cat version.txt)
mkdir -p build/generated/com/lucmsilva/dsat2me
sed "s/@VERSION@/$VERSION/" toolkit/Version.java.in > build/generated/com/lucmsilva/dsat2me/Version.java
echo build/generated/com/lucmsilva/dsat2me/Version.java >> build/src.txt
javac -source 7 -target 7 -classpath build/stubs -d build/classes @build/src.txt 2>/dev/null
BASE_URL=${DSAT2ME_BASE_URL:-}
sed "s/@VERSION@/$VERSION/; s|@BASE_URL@|$BASE_URL|" toolkit/manifest.mf > build/manifest.mf
export JAVA_HOME=$(dirname $(dirname $(readlink -f $(command -v javac))))
export PATH="$JAVA_HOME/bin:$PATH"
cp -r res/. build/classes/
echo "== proguard (shrink/optimize/preverify, no obfuscation) =="
proguard @toolkit/proguard.cfg
python3 toolkit/package.py .
python3 toolkit/check-cldc.py dist/dsat2me.jar
