# Basis-Image: Playwright-Image (Node, Chromium) plus JRE 21 und Quarkus fast-jar (ADR 0001).
ARG PLAYWRIGHT_VERSION=1.65.1

FROM maven:3.9.11-eclipse-temurin-21 AS backend-build
WORKDIR /build/backend
COPY backend/pom.xml .
RUN mvn -B -q dependency:go-offline
COPY backend/src src
# Quinoa baut das Angular-Frontend (../frontend) beim Maven-Build mit
COPY frontend /build/frontend
RUN mvn -B -q package -DskipTests

FROM node:24-bookworm-slim AS runtime-build
WORKDIR /build
COPY runtime/package.json runtime/package-lock.json ./
RUN npm ci --ignore-scripts
COPY runtime/tsconfig.json runtime/tsconfig.build.json ./
COPY runtime/src src
RUN npm run build && npm prune --omit=dev --ignore-scripts

FROM mcr.microsoft.com/playwright:v${PLAYWRIGHT_VERSION}-noble
RUN apt-get update \
 && apt-get install -y --no-install-recommends openjdk-21-jre-headless \
 && rm -rf /var/lib/apt/lists/*

COPY --from=backend-build /build/backend/target/quarkus-app /opt/basis/backend
COPY --from=runtime-build /build/package.json /opt/basis/runtime/package.json
COPY --from=runtime-build /build/dist /opt/basis/runtime/dist
COPY --from=runtime-build /build/node_modules /opt/basis/runtime/node_modules
COPY example-package /opt/package
# Szenarien importieren @basis/runtime aus dem Paket heraus
RUN mkdir -p /opt/package/node_modules/@basis && ln -s /opt/basis/runtime /opt/package/node_modules/@basis/runtime

RUN mkdir -p /data /config && chown pwuser:pwuser /data
USER pwuser
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s \
  CMD node -e "fetch('http://localhost:8080/q/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"
ENTRYPOINT ["java", "-jar", "/opt/basis/backend/quarkus-run.jar"]
