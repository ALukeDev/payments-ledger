# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk-alpine AS build
ARG SERVICE
WORKDIR /source
COPY gradlew settings.gradle ./
COPY gradle gradle
COPY ledger-service/build.gradle ledger-service/
COPY notifications-service/build.gradle notifications-service/
COPY ${SERVICE}/src ${SERVICE}/src
RUN --mount=type=cache,target=/root/.gradle,sharing=locked ./gradlew --no-daemon :${SERVICE}:bootJar
RUN java -Djarmode=tools -jar ${SERVICE}/build/libs/${SERVICE}-0.0.1-SNAPSHOT.jar extract --destination /app \
    && mv /app/*.jar /app/service.jar

FROM eclipse-temurin:25-jre-alpine
RUN adduser -S -D -H service
USER service
WORKDIR /app
COPY --from=build /app/lib lib
COPY --from=build /app/service.jar ./
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=6 \
    CMD wget -q -O /dev/null http://127.0.0.1:9080/actuator/health/readiness
ENTRYPOINT ["java", "-jar", "service.jar"]
