#!/bin/sh
cd "$(dirname "$0")"
mkdir -p out
javac -encoding UTF-8 -d out src/*.java || { echo "Necesitas instalar un JDK (Java 11 o superior)."; exit 1; }
java -Dfile.encoding=UTF-8 -cp out Servidor "$@"
