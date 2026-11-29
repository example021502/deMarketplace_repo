# ---- build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- run ----
FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --uid 10001 demarket
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
RUN mkdir -p /app/uploads /app/uploads-private && chown -R demarket /app
USER demarket
EXPOSE 8443
# TLS is terminated by the platform in front of the container (SSL_ENABLED=false + X-Forwarded-Proto),
# or by Spring itself when a keystore is mounted and SSL_ENABLED=true.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
