FROM node:22.22.2-bookworm-slim AS node

FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY . .
RUN mvn -B -ntp -pl client -am -Dmaven.test.skip=true package
RUN apt-get update \
    && apt-get install -y --no-install-recommends mono-runtime golang-go \
    && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
RUN mkdir -p /tmp/lsp-installer \
    && mkdir -p /opt/xide/lsp-workspace \
    && javac -cp /workspace/client/target/client-all.jar \
        -d /tmp/lsp-installer /workspace/infra/client/InstallLanguageServers.java \
    && java -cp /workspace/client/target/client-all.jar:/tmp/lsp-installer InstallLanguageServers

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
        mono-runtime golang-go gcc \
    && rm -rf /var/lib/apt/lists/*

COPY --from=node /usr/local/bin/node /usr/local/bin/node

WORKDIR /opt/xide
COPY --from=build /workspace/client/target/client-all.jar /opt/xide/client.jar
COPY --from=build /root/.simpleide/lsp /root/.simpleide/lsp

ENTRYPOINT ["java", "-jar", "/opt/xide/client.jar"]
