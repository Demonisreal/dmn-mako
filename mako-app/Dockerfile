FROM eclipse-temurin:25.0.5.1_2-jdk-noble@sha256:c7eef3dfeb81468533ea48c67bddaa8c7ca916454259e4d0d734d12bcff8e125 AS build
WORKDIR /build
ENV MAVEN_OPTS=-Xmx1g
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
COPY mvnw ./
COPY .mvn .mvn
COPY pom.xml ./
COPY mako-kalender/pom.xml mako-kalender/
COPY mako-edifact/pom.xml mako-edifact/
COPY mako-testdaten/pom.xml mako-testdaten/
COPY mako-app/pom.xml mako-app/
COPY mako-simulator/pom.xml mako-simulator/
RUN ./mvnw -B -pl mako-app -am dependency:go-offline
COPY mako-kalender/src mako-kalender/src
COPY mako-edifact/src mako-edifact/src
COPY mako-testdaten/src mako-testdaten/src
COPY mako-simulator/src mako-simulator/src
COPY regeln regeln
COPY mako-app/src mako-app/src
RUN ./mvnw -B -pl mako-app -am package -DskipTests
RUN java -Djarmode=tools -jar mako-app/target/mako-app-*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25.0.5.1_2-jre-noble@sha256:2ec98aa522c472deadfd2b7c5b39bca680e33ef522a53a72f10789bdf89a6bb5
RUN groupadd --gid 10001 mako \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin mako
WORKDIR /app
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
RUN mkdir /austausch && chown 10001:10001 /austausch
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8080; printf 'GET /actuator/health HTTP/1.0\\r\\n\\r\\n' >&3; read -r status <&3; [[ $status == *' 200 '* ]]"]
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "org.springframework.boot.loader.launch.JarLauncher"]
