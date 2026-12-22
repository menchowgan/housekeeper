FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
COPY settings-docker.xml /tmp/settings-docker.xml
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -s /tmp/settings-docker.xml verify

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=build /workspace/target/housekeeper-*.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
