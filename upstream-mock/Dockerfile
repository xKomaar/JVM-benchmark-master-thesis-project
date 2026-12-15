FROM eclipse-temurin:25-jdk AS build

WORKDIR /workspace

COPY gradlew gradlew
COPY gradlew.bat gradlew.bat
COPY settings.gradle.kts settings.gradle.kts
COPY build.gradle.kts build.gradle.kts
COPY gradle.properties gradle.properties
COPY gradle gradle
COPY common-contracts common-contracts
COPY upstream-mock upstream-mock

RUN chmod +x gradlew
RUN mkdir -p common-domain common-scenarios db-migrations app-servlet app-reactive jmh-bench
RUN ./gradlew --no-daemon :upstream-mock:bootJar

FROM eclipse-temurin:25-jre

WORKDIR /app

COPY --from=build /workspace/upstream-mock/build/libs/*.jar app.jar

EXPOSE 8082

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
