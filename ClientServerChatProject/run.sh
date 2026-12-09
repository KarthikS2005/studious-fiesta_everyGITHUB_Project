#!/bin/sh
mkdir -p out
javac -d out src/ChatApp.java || exit 1
java -cp out ChatApp
