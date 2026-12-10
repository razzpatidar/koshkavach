FROM eclipse-temurin:25-jdk@sha256:52caa0722fa695e3a66e032aaae9d3aac46662fdb8b63dfa81456050226eed75 AS build
WORKDIR /source
COPY gradle gradle
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY core/build.gradle.kts core/build.gradle.kts
COPY app/build.gradle.kts app/build.gradle.kts
# Cache plugin/dependency resolution independently of application source changes.
RUN bash ./gradlew :app:dependencies --configuration runtimeClasspath --no-daemon --console=plain
COPY core/src/main core/src/main
COPY app/src/main app/src/main
RUN bash ./gradlew packageApp --no-daemon --console=plain

FROM eclipse-temurin:25-jre@sha256:dfc3c9a1ed9f76349636383b3d207457dbf79738a392d6318a02a4f893931658
WORKDIR /app
COPY --from=build --chown=10001:10001 /source/app/build/quarkus-app/ ./
USER 10001:10001
ENV KAVACH_HOST=0.0.0.0 AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "quarkus-run.jar"]
