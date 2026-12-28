# syntax=docker/dockerfile:1
# Multi-arch (amd64 locally, arm64 on the Oracle A1 VM): BuildKit supplies
# TARGETARCH, and the Node tarball is downloaded to match it.
FROM maven:3.9-eclipse-temurin-21 AS build

# Node 26 must exist inside the Maven build: generate-resources runs
# tag/build.mjs through exec-maven-plugin to bundle the tag into the jar.
ARG TARGETARCH
RUN case "$TARGETARCH" in \
      amd64) NODE_ARCH=x64 ;; \
      arm64) NODE_ARCH=arm64 ;; \
      *) echo "unsupported TARGETARCH: $TARGETARCH" >&2; exit 1 ;; \
    esac \
    && apt-get update \
    && apt-get install -y --no-install-recommends curl xz-utils ca-certificates libatomic1 \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL "https://nodejs.org/dist/v26.8.1/node-v26.8.1-linux-${NODE_ARCH}.tar.xz" \
       | tar -xJ -C /usr/local --strip-components=1 \
    && node -v && npm -v

WORKDIR /src
# Copy dependency manifests first so npm ci caches across code changes.
COPY tag/package.json tag/package-lock.json ./tag/
RUN npm ci --prefix tag

COPY backend/ backend/
COPY tag/ tag/
RUN cd backend && mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 relay
COPY --from=build /src/backend/target/*.jar /app/relay.jar
USER relay
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/relay.jar"]
