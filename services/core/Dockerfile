# Keep the Gradle version the same as in gradle/wrapper/gradle-wrapper.properties.
FROM gradle:9.9.4-jdk21-alpine AS build
WORKDIR /build
COPY settings.gradle.kts build.gradle.kts gradle.lockfile ./
COPY src src
# The cache keeps downloads between builds, including failed ones.
RUN --mount=type=cache,target=/home/gradle/.gradle gradle --no-daemon bootJar \
 && java -Djarmode=tools -jar build/libs/core-*.jar extract --destination extracted \
 && mv extracted/core-*.jar extracted/core.jar

FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -H -u 10001 app
WORKDIR /app
COPY --from=build /build/extracted/lib lib
COPY --from=build /build/extracted/core.jar core.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=4s --start-period=60s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/health/ready || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "core.jar"]
