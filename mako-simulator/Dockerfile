FROM eclipse-temurin:26.0.2.1_1-jdk-noble@sha256:9c0e8eddecccc0d5679b317b0c90fa7103ad25cae33df1c00280675eb681c7f8 AS build
WORKDIR /build
ENV MAVEN_OPTS=-Xmx1g
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
COPY mvnw ./
COPY .mvn .mvn
COPY pom.xml ./
COPY mako-edifact/pom.xml mako-edifact/
COPY mako-app/pom.xml mako-app/
COPY mako-simulator/pom.xml mako-simulator/
RUN ./mvnw -B -pl mako-simulator -am dependency:go-offline
COPY mako-simulator/src mako-simulator/src
RUN ./mvnw -B -pl mako-simulator -am package -DskipTests
RUN java -Djarmode=tools -jar mako-simulator/target/mako-simulator-*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:26.0.2.1_1-jre-noble@sha256:adfd44c114916dc79fa9a24087fbac34252096edb9892d1c2d9d82db3f8947b3
RUN groupadd --gid 10001 mako \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin mako
WORKDIR /app
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER 10001:10001
EXPOSE 8081
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8081; printf 'GET /actuator/health HTTP/1.0\\r\\n\\r\\n' >&3; read -r status <&3; [[ $status == *' 200 '* ]]"]
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
