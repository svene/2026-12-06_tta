#!/bin/sh
# usage: archcheck.sh <project> <label>: installs the inbound modules without tests, runs ArchitectureTest only
cd "$1" || exit 1; L=${LOGS:-$OLDPWD/logs}/arch-$2.log
./mvnw -B -q install -DskipTests -Dskip.npm -Dskip.installnodenpm > $L.install 2>&1 || { echo install failed; tail -20 $L.install; exit 1; }
./mvnw -B test -pl app-server -Dtest=ArchitectureTest -Dsurefire.failIfNoSpecifiedTests=false > $L 2>&1; echo "exit $?"
grep -E '^Cycle detected|violated|^(Method|Class|Field|Constructor) <' $L | sort -u | cut -c1-260
