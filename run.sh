#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f "release/SimMeeting.jar" ]; then
  echo "[SimMeeting] release/SimMeeting.jar 不存在，尝试使用 Maven 构建..."
  mvn -q -DskipTests package
  mkdir -p release
  cp target/SimMeeting.jar release/SimMeeting.jar
fi

if ! command -v java >/dev/null 2>&1; then
  echo "[SimMeeting] 未找到 java。请先安装 JDK 17 或更高版本。"
  exit 1
fi

exec java -Dfile.encoding=UTF-8 -Dsimmeeting.home="$PWD" -jar release/SimMeeting.jar "$@"
