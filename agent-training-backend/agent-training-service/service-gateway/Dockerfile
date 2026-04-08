# 构建阶段
FROM eclipse-temurin:17-jdk-alpine AS builder

WORKDIR /app

# 复制父 POM 和依赖模块
COPY pom.xml .
COPY agent-training-common ../agent-training-common
COPY agent-training-service/service-gateway/pom.xml ./pom.xml
COPY agent-training-service/service-gateway/src ./src

# 使用多阶段构建，减少镜像大小
RUN apk add --no-cache maven \
    && mvn clean package -DskipTests -q \
    && mv target/*.jar app.jar

# 运行阶段
FROM eclipse-temurin:17-jre-alpine

# 安装必要的工具（用于健康检查）
RUN apk add --no-cache curl

# 创建非 root 用户运行应用
RUN addgroup -S spring && adduser -S spring -G spring

WORKDIR /app

# 复制构建好的 jar 文件
COPY --from=builder /app/app.jar app.jar

# 设置文件权限
RUN chown spring:spring app.jar

USER spring:spring

# JVM 参数优化
ENV JAVA_OPTS="-XX:+UseG1GC \
    -XX:MaxRAMPercentage=75.0 \
    -XX:InitialRAMPercentage=50.0 \
    -XX:+UseContainerSupport \
    -XX:MaxMetaspaceSize=256m \
    -XX:+HeapDumpOnOutOfMemoryError \
    -XX:HeapDumpPath=/tmp/heapdump.hprof \
    -Djava.security.egd=file:/dev/./urandom \
    -Dspring.backgroundpreinitializer.ignore=true \
    -Dspring.jmx.enabled=false"

# 暴露端口
EXPOSE 8080

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/actuator/health || exit 1

# 启动命令
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
