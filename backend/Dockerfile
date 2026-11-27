FROM gradle:9.8.1-jdk17-jammy AS build

WORKDIR /workspace

COPY settings.gradle build.gradle ./
COPY src ./src

RUN gradle --no-daemon bootJar -x test

FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

RUN useradd --system --uid 10001 --create-home app
COPY --from=build --chown=app:app /workspace/build/libs/backend-0.0.1-SNAPSHOT.jar /app/app.jar

USER app

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
