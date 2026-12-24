FROM maven:3.9-eclipse-temurin-21 AS b
WORKDIR /a
COPY settings.xml /root/.m2/settings.xml
COPY pom.xml .
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
COPY --from=b /a/target/app.jar /app.jar
ENTRYPOINT ["java","-jar","/app.jar"]