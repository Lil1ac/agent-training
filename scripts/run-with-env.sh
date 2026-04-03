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

# 逐行导出 .env（跳过注释、空行、行尾注释）
# 支持 key=value # comment 风格，并避免行内注释被当做值
while IFS= read -r line; do
  # Remove inline comments (但避免移除值中的 # 字符，假定 # 后是注释)
  line="${line%%#*}"
  line="${line%%$'\r'}"
  [[ "$line" =~ ^[[:space:]]*$ ]] && continue
  [[ "$line" =~ ^[[:space:]]*# ]] && continue
  if [[ "$line" != *=* ]]; then
    continue
  fi
  key="$(echo "${line%%=*}" | xargs)"
  value="$(echo "${line#*=}" | xargs)"
  export "$key=$value"
done < "$ENV_FILE"

# 运行前速查敏感/必需变量是否存在，缺失则 fail-fast
required_vars=(SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD DIFY_API_BASE_URL)
for var in "${required_vars[@]}"; do
  if [[ -z "${!var}" ]]; then
    echo "[ERROR] Required env variable '$var' not set. 请检查 .env 或环境变量。"
    exit 1
  fi
done

cd "$ROOT_DIR/agent-training-backend"
mvn -f "agent-training-service/$SERVICE/pom.xml" spring-boot:run
