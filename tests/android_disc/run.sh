#!/bin/bash
# Prueba del lector de imágenes de disco (DiscImage) y de CopyFormats en el PC, sin Android:
#   tests/android_disc/run.sh
# Crea un venv temporal con pycdlib, genera las imágenes con una carpeta de juego falsa, compara cada archivo
# leído con el original (SHA-256) y lo borra todo al acabar.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
APP=$HERE/../../android/app/src/main/java/com/nfsu2/androidevolved
JAVA_HOME=${JAVA_HOME:-$HOME/Proyectos/mw/jdk}
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
python3 -m venv "$WORK/venv" && "$WORK/venv/bin/pip" -q install pycdlib
mkdir "$WORK/imagenes" "$WORK/clases"
"$WORK/venv/bin/python" -I "$HERE/make_images.py" "$WORK/imagenes"
"$JAVA_HOME/bin/javac" -d "$WORK/clases" "$APP/DiscImage.java" "$APP/CopyFormats.java" \
    "$HERE/com/nfsu2/androidevolved/DiscImageCheck.java" "$HERE/DiscImageTest.java"
"$JAVA_HOME/bin/java" -Dstdout.encoding=UTF-8 -cp "$WORK/clases" DiscImageTest "$WORK/imagenes"
