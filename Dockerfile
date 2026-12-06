FROM eclipse-temurin:25-jdk@sha256:eb239215d8ac266fa3bee3a79b24274dcfb53ce7e762d24d2147685435b1aaec AS build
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

FROM eclipse-temurin:25-jre@sha256:9d77fb5aea608a432ba5d27f56955e785b8f7f2f646672f702d1c662d4de556c
WORKDIR /app
COPY --from=build --chown=10001:10001 /source/app/build/quarkus-app/ ./
USER 10001:10001
ENV KAVACH_HOST=0.0.0.0 AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "quarkus-run.jar"]
