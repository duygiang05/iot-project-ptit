FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -q package

FROM eclipse-temurin:21-jre
ENV TZ=UTC JAVA_TOOL_OPTIONS="-Duser.timezone=UTC"
WORKDIR /app
RUN useradd --system --uid 10001 appuser
COPY --from=build /build/target/smartcane-backend-0.1.0-SNAPSHOT.jar /app/backend.jar
USER 10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/backend.jar"]
