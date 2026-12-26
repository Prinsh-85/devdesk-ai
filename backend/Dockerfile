# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-alpine AS builder
ARG SERVICE
WORKDIR /workspace

COPY ${SERVICE}/mvnw ./mvnw
COPY ${SERVICE}/.mvn ./.mvn
COPY ${SERVICE}/pom.xml ./pom.xml
RUN chmod +x ./mvnw && ./mvnw -B dependency:go-offline

COPY ${SERVICE}/src ./src
RUN ./mvnw -B -DskipTests package && \
    JAR_FILE=$(find target -maxdepth 1 -type f -name "*.jar" ! -name "*.original" | head -n 1) && \
    cp "${JAR_FILE}" /workspace/app.jar

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S devdesk && adduser -S devdesk -G devdesk
USER devdesk
COPY --from=builder /workspace/app.jar /app/app.jar

ENTRYPOINT ["java", "-Duser.timezone=Asia/Kolkata", "-jar", "/app/app.jar"]
