#!/usr/bin/env bash
# 从项目根目录加载 .env 再启动指定 Spring Boot 服务（解决 Maven 不读 .env 的问题）
# 用法：./scripts/run-with-env.sh service-resource  或  bash scripts/run-with-env.sh service-lab
set -e
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env"
SERVICE="${1:-service-resource}"

case "$SERVICE" in
  service-gateway|service-task|service-execution|service-lab|service-user|service-resource) ;;
  *) echo "未知的平台服务" >&2; exit 1 ;;
esac

if [[ ! -f "$ENV_FILE" ]]; then
  echo "未找到 .env，请从 .env.example 复制并填写：cp .env.example .env"
  exit 1
fi

# 逐行导出 .env（跳过注释、空行、行尾注释）
# 支持 key=value # comment 风格，并避免行内注释被当做值
while IFS= read -r line || [[ -n "$line" ]]; do
  # 只用 Bash 内建语法处理键值，避免让 xargs 把密钥展开为子进程参数。
  line="${line%%#*}"
  if [[ ! "$line" =~ ^[[:space:]]*([a-zA-Z_][a-zA-Z_0-9]*)[[:space:]]*=[[:space:]]*(.*)$ ]]; then
    continue
  fi
  key="${BASH_REMATCH[1]}"
  value="${BASH_REMATCH[2]}"
  value="${value%"${value##*[![:space:]]}"}"
  if [[ "$value" == \"*\" || "$value" == \'*\' ]]; then
    value="${value:1:${#value}-2}"
  fi
  case "$key" in
    SPRING_*|GATEWAY_*|SERVER_*|NACOS_*|JWT_*|SERVICE_*|INTERNAL_*|LAB_*|TASK_*|USER_*|WORKFLOW_*|ECNU_*|REDIS_*|RABBITMQ_*|MANAGEMENT_*)
      export "$key=$value" ;;
  esac
done < "$ENV_FILE"

# 根配置和父进程都可能提供凭据。开发模式下也只给持有该能力的服务注入。
for key in "${!TASK_AI_@}" "${!RUNNER_@}" "${!WORKFLOW_SANDBOX_@}" "${!WORKFLOW_MCP_@}" \
           "${!ECNU_@}" "${!WORKFLOW_MODEL_@}" "${!WORKFLOW_EMBEDDING_@}" "${!WORKFLOW_DOCUMENTS_@}" "${!WORKFLOW_STORAGE_@}" "${!WORKFLOW_RERANK_@}"; do
  case "$key" in
    RUNNER_*) unset "$key" ;;
    ECNU_*) if [[ "$SERVICE" != service-resource ]]; then unset "$key"; fi ;;
    TASK_AI_*) if [[ "$SERVICE" != service-task ]]; then unset "$key"; fi ;;
    WORKFLOW_SANDBOX_*|WORKFLOW_MCP_*) if [[ "$SERVICE" != service-lab ]]; then unset "$key"; fi ;;
    WORKFLOW_MODEL_*|WORKFLOW_EMBEDDING_*|WORKFLOW_DOCUMENTS_*|WORKFLOW_RERANK_*|WORKFLOW_STORAGE_*)
      if [[ "$SERVICE" != service-resource ]]; then unset "$key"; fi ;;
  esac
done

required_vars=(SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD)
for var in "${required_vars[@]}"; do
  if [[ -z "${!var}" ]]; then
    echo "[ERROR] Required env variable '$var' not set. 请检查 .env 或环境变量。"
    exit 1
  fi
done

cd "$ROOT_DIR/agent-training-backend"
mvn -f "agent-training-service/$SERVICE/pom.xml" spring-boot:run
