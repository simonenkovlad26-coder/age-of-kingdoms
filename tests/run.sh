#!/bin/sh
# Перевірка ядра економіки без Minecraft
set -e
cd "$(dirname "$0")/.."
rm -rf build/core && mkdir -p build/core
javac -encoding UTF-8 -d build/core $(find src/main/java/ua/simolab/aok/core tests/core -name '*.java')
java -Dstdout.encoding=UTF-8 -cp build/core ua.simolab.aok.core.EconomyCheck
