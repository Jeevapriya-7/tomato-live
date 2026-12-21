FROM maven:3.9-eclipse-temurin-21 AS b
WORKDIR /a
COPY pom.xml .
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
COPY --from=b /a/target/app.jar /app.jar
CMD ["java","-jar","/app.jar"]
