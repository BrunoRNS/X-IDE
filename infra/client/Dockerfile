FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY . .
RUN mvn -B -ntp -pl client -am -DskipTests package

FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        openjdk-17-jre \
        ca-certificates \
        fonts-dejavu-core \
        libfontconfig1 \
        libfreetype6 \
        libgtk-3-0 \
        libx11-6 \
        libxext6 \
        libxi6 \
        libxinerama1 \
        libxrandr2 \
        libxrender1 \
        libxtst6 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /opt/xide
COPY --from=build /workspace/client/target/client-all.jar /opt/xide/client.jar

ENTRYPOINT ["java", "-jar", "/opt/xide/client.jar"]
