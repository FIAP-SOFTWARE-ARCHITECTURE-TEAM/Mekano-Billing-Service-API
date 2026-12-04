FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY billing-domain/pom.xml billing-domain/pom.xml
COPY billing-application/pom.xml billing-application/pom.xml
COPY billing-infrastructure/pom.xml billing-infrastructure/pom.xml
COPY billing-rest/pom.xml billing-rest/pom.xml
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
COPY billing-domain billing-domain
COPY billing-application billing-application
COPY billing-infrastructure billing-infrastructure
COPY billing-rest billing-rest
RUN ./mvnw -B -ntp package -pl billing-rest -am -DskipTests

FROM eclipse-temurin:17-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --create-home billing
WORKDIR /deployments
COPY --from=build --chown=10001:10001 /workspace/billing-rest/target/quarkus-app/ ./
USER 10001
ENV QUARKUS_HTTP_HOST=0.0.0.0
EXPOSE 8083
ENTRYPOINT ["java", "-jar", "/deployments/quarkus-run.jar"]
