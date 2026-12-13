# Java bytecode runs on any processor, so the build always uses the machine's own. Emulating ARM would take many times
# as long.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /app
# Dependencies change rarely. Downloading them in a layer of their own keeps rebuilds fast.
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B package -DskipTests \
    && java -Djarmode=tools -jar target/flashsale-*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./
# Any number except 0 (root) will do. Creating a named user would be the only command here that needs emulation.
USER 10001
EXPOSE 8080
ENV SERVER_PORT=8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -sf http://localhost:8080/actuator/health/readiness > /dev/null
# The heap follows the container's memory limit. exec form, so that Java receives the stop signal and shuts down cleanly.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+ExitOnOutOfMemoryError", "org.springframework.boot.loader.launch.JarLauncher"]
