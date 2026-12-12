#!/bin/sh
# usage: timeit.sh <project-dir> <label> <runs> [verify]
# Times the generate-sources phase (npm skipped) and optionally full verify. Logs go to ../logs/<label>-*.log
P=$1; L=$2; N=$3; V=$4
LOGS=${LOGS:-$PWD/logs}; mkdir -p $LOGS
cd "$P" || exit 1
TS="-Dorg.slf4j.simpleLogger.showDateTime=true -Dorg.slf4j.simpleLogger.dateTimeFormat=HH:mm:ss.SSS"
i=1; while [ $i -le $N ]; do
  s=$(date +%s.%N)
  ./mvnw -B $TS generate-sources -Dskip.npm -Dskip.installnodenpm > $LOGS/$L-gen-$i.log 2>&1 || { echo "gen FAILED"; exit 1; }
  e=$(date +%s.%N)
  # sum of generator mojo time: from each openapi-generator start line to the next mojo/project line
  g=$(awk '
    function t(s){split(s,a,":");return a[1]*3600+a[2]*60+a[3]}
    /--- .*openapi-generator/ {if(st)sum+=t($1)-st; st=t($1); next}
    /--- |Building |Reactor Summary/ {if(st){sum+=t($1)-st; st=0}}
    END{printf "%.2f", sum}' $LOGS/$L-gen-$i.log)
  n=$(grep -c -- '--- .*openapi-generator' $LOGS/$L-gen-$i.log)
  printf "%s gen run %d: wall %.2f s, generator mojos %s s (%d executions)\n" $L $i $(echo "$e - $s" | bc) $g $n
  if [ "$V" = verify ]; then
    s=$(date +%s.%N)
    ./mvnw -B verify > $LOGS/$L-verify-$i.log 2>&1 || { echo "verify FAILED"; exit 1; }
    e=$(date +%s.%N)
    printf "%s verify run %d: wall %.2f s\n" $L $i $(echo "$e - $s" | bc)
  fi
  i=$((i+1))
done
