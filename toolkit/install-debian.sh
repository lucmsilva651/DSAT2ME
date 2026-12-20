#!/bin/sh
# J2ME toolkit for Debian.
# Instala JDK 17, ProGuard (preverify CLDC) e utilitarios.
# Uso: sh install-debian.sh
set -e
sudo apt-get update
sudo DEBIAN_FRONTEND=noninteractive apt-get install -y \
    openjdk-17-jdk-headless proguard cmake python3 curl unzip git
echo
javac -version
proguard 2>&1 | head -1 || true
echo "Toolkit pronto. Na pasta do projeto: ./build.sh"

# Emulador de referencia do projeto: KEmulator
if [ ! -d "$HOME/KEmulator" ]; then
    git clone https://github.com/shinovon/KEmulator "$HOME/KEmulator" || \
        echo "Clone do KEmulator falhou; baixe manualmente de https://github.com/shinovon/KEmulator"
fi
