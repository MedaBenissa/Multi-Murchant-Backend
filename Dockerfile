FROM eclipse-temurin:26-jdk AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY libraries libraries
COPY services services
RUN chmod +x gradlew && ./gradlew --no-daemon bootJar --max-workers=2

FROM eclipse-temurin:26-jre
ARG SERVICE
COPY --from=build /app/services/${SERVICE}/build/libs/${SERVICE}.jar /app.jar
USER 10001
ENTRYPOINT ["java","-Xmx192m","-XX:ActiveProcessorCount=2","-jar","/app.jar"]
