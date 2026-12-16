#!/usr/bin/env bash
# Builds the single-file Linux app: dist/Geraet (+ dist/Geraet.sha256)
# Needs: Python 3.10+, then:  pip install pyside6-essentials pyinstaller certifi
set -euo pipefail
cd "$(dirname "$0")"
pyinstaller --onefile --noconfirm --windowed --name Geraet \
  --hidden-import certifi --collect-data certifi \
  --add-data "fonts:fonts" --add-data "scenarios:scenarios" \
  --exclude-module tkinter --exclude-module PySide6.QtNetwork \
  --exclude-module PySide6.QtQml --exclude-module PySide6.QtQuick \
  geraet.py
(cd dist && sha256sum Geraet > Geraet.sha256)
./dist/Geraet --version | head -1
