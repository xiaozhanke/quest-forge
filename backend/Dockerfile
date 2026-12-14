# 第一阶段：Maven 编译打包后端可执行 JAR
FROM maven:3.9.11-eclipse-temurin-21 AS builder

WORKDIR /build

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests -Ppro clean package && \
    cp target/quest-forge-backend-*.jar /build/app.jar

# 第二阶段：精简 JRE 21 运行时
FROM eclipse-temurin:21-jre-noble

ENV TZ=Asia/Shanghai \
    SPRING_PROFILES_ACTIVE=pro \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

RUN apt-get update && \
    apt-get install -y --no-install-recommends curl tzdata && \
    ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone && \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app
RUN mkdir -p /var/lib/quest-forge/files /app/logs

COPY --from=builder /build/app.jar /app/app.jar

EXPOSE 6060

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=5 \
    CMD curl -fsS http://127.0.0.1:6060/api/auth/csrf >/dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dspring.profiles.active=${SPRING_PROFILES_ACTIVE} -jar /app/app.jar"]
