#!/bin/bash
# The iPhone app's own numbers, texts and JSON against real Java, with two million random comparisons. Needs a Java 21 in JAVA_HOME.
# Copies of the shims get package names of their own, so that both can stand in one program.
set -e
cd "$(dirname "$0")"; S=../shared/src/iosMain/kotlin; O=build/shims; mkdir -p $O
sed 's/^package java.math/package sh.math/' $S/java/math/Big.kt > $O/Big.kt
sed 's/^package org.json/package sh.json/' $S/org/json/Json.kt > $O/Json.kt
{ echo 'package sh.lang'; echo 'import sh.math.*'; sed -n '/^\/\*\* %d %s/,/^val Any.javaClass/p' $S/java/lang/Lang.kt | sed '/^val Any.javaClass/d; s/internal object Format/object Format/; s/java.math.BigInteger/sh.math.BigInteger/g'; } > $O/Format.kt
../gradlew -p . -q --max-workers=2 --console=plain run
