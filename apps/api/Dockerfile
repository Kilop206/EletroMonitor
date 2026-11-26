FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace/apps/api
COPY apps/api/pom.xml .
COPY apps/api/src ./src
COPY packages/mqtt-contracts/v1 /workspace/packages/mqtt-contracts/v1
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /workspace/apps/api/target/eletromonitor-api.jar ./app.jar
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60.0", "-jar", "/app/app.jar"]
