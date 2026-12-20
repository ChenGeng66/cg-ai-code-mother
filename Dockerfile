# ---------- 构建阶段 ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 先复制 pom 并预热依赖缓存，源码变更时无需重新下载依赖
COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# ---------- 运行阶段 ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /build/target/cg-ai-code-mother-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8123
ENTRYPOINT ["java", "-jar", "app.jar"]
