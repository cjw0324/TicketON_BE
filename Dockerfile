# 서버 3개가 같은 Gradle 멀티 모듈에서 빌드되므로 Dockerfile 하나를 MODULE 인자로 공유한다
#   docker build --build-arg MODULE=queue-server -t queue-server:local .
ARG MODULE

FROM eclipse-temurin:21-jdk AS builder
ARG MODULE
WORKDIR /src

# 의존성 해석만 먼저 해 두면 소스만 바뀐 빌드에서 다운로드를 건너뛴다
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
COPY service/main-server/build.gradle service/main-server/
COPY service/queue-server/build.gradle service/queue-server/
COPY service/message-dispatcher/build.gradle service/message-dispatcher/
COPY service/user/build.gradle service/user/
COPY service/common/build.gradle service/common/
RUN --mount=type=cache,target=/root/.gradle ./gradlew :${MODULE}:dependencies --no-daemon -q > /dev/null

COPY service ./service
RUN --mount=type=cache,target=/root/.gradle ./gradlew :${MODULE}:bootJar --no-daemon -q \
 && find service/${MODULE}/build/libs -name '*.jar' ! -name '*-plain.jar' -exec cp {} /app.jar \;

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --uid 10001 --no-create-home app && mkdir -p /app/uploads /app/config && chown -R app /app
COPY --from=builder /app.jar app.jar
USER 10001

# 컨테이너 메모리 제한 기준으로 힙을 잡는다 (기본값 25%는 너무 작고, 100%면 OOMKilled)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
# 비밀값은 /app/config/application-secret.yml (k8s Secret 마운트). ./config는 Spring Boot 기본 설정 위치
ENTRYPOINT ["java", "-Dspring.profiles.active=prod", "-jar", "app.jar"]
