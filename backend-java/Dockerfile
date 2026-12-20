# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-noble AS build
RUN apt-get update && apt-get install --no-install-recommends -y unzip && rm -rf /var/lib/apt/lists/*
RUN useradd --create-home --uid 10001 build && install -d -o build -g build /build
WORKDIR /build
COPY --chown=build:build . .
USER build
RUN --mount=type=cache,target=/home/build/.m2,uid=10001,gid=10001 ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-noble
# Apply Ubuntu security updates while the runtime base image catches up.
RUN apt-get update \
    && apt-get install --only-upgrade --no-install-recommends -y libc-bin libc6 locales login passwd \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --uid 10001 --no-create-home market
WORKDIR /app
COPY --from=build /build/target/market-prediction-0.1.0.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
