# Multi-stage build: compile with Maven, run on a smaller Java 21 runtime image.
FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG MAVEN_MIRROR_URL=""
WORKDIR /workspace
COPY pom.xml .
COPY checkstyle.xml .
COPY src ./src
RUN if [ -n "$MAVEN_MIRROR_URL" ]; then \
      mkdir -p /root/.m2 && \
      printf '<settings><mirrors><mirror><id>mirror</id><mirrorOf>central</mirrorOf><url>%s</url></mirror></mirrors></settings>\n' "$MAVEN_MIRROR_URL" > /root/.m2/settings.xml; \
    fi && \
    mvn -B -ntp -DskipTests -Dmaven.artifact.threads=3 package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 spring
COPY --from=build /workspace/target/paylink-0.0.1-SNAPSHOT.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
