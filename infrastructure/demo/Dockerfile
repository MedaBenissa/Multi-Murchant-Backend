FROM eclipse-temurin:26-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY services services
COPY src src
RUN chmod +x gradlew && ./gradlew --no-daemon :services:api:bootJar :payment-service:bootJar
FROM eclipse-temurin:26-jre
ARG JAR
COPY --from=build /app/services/${JAR} /app.jar
USER 10001
ENTRYPOINT ["/bin/sh", "-ec"]
CMD ["exec java -jar /app.jar"]
