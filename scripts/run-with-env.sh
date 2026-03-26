#!/usr/bin/env bash
# 从项目根目录加载 .env 再启动指定 Spring Boot 服务（解决 Maven 不读 .env 的问题）
# 用法：./scripts/run-with-env.sh service-dify-admin  或  bash scripts/run-with-env.sh service-lab
set -e
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env"
SERVICE="${1:-service-dify-admin}"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "未找到 .env，请从 .env.example 复制并填写：cp .env.example .env"
  exit 1
fi

# 逐行导出 .env（跳过注释和空行）
while IFS= read -r line; do
  [[ "$line" =~ ^#.*$ ]] && continue
  [[ -z "${line// /}" ]] && continue
  key="${line%%=*}"
  value="${line#*=}"
  export "$key=$value"
done < "$ENV_FILE"

cd "$ROOT_DIR/agent-training-backend"
mvn -f "agent-training-service/$SERVICE/pom.xml" spring-boot:run
