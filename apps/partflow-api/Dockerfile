# 빌드 컨텍스트는 저장소 루트다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY apps apps
RUN ./gradlew :apps:partflow-api:bootJar --no-daemon

FROM eclipse-temurin:21-jre
# root가 아닌 계정으로 실행한다.
RUN useradd --system --no-create-home --uid 10001 app
WORKDIR /app
COPY --from=build /workspace/apps/partflow-api/build/libs/partflow-api.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
