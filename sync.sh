#!/bin/bash
# Mirror local sources to himtenduh (build happens there). Usage: ./sync.sh
rsync -a --delete --exclude build --exclude .gradle --exclude .gradle-home --exclude .android-user-home --exclude local.properties --exclude keystore.properties \
  /home/raj/QRStudio/ himtenduh:RJ/QRStudio/ --exclude docs/ARCHITECTURE.md.bak
