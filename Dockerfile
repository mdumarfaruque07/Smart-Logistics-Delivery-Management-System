FROM node:22-bookworm-slim AS dashboard
WORKDIR /web
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM gcc:14-bookworm AS router
WORKDIR /build
COPY route-engine/src/ ./
RUN g++ -std=c++14 -O2 -static main.cpp -o route.exe

FROM maven:3.9-eclipse-temurin-17 AS backend
WORKDIR /project
COPY backend/pom.xml backend/
COPY backend/src/ backend/src/
COPY route-engine/data/ route-engine/data/
COPY --from=dashboard /web/dist/ backend/src/main/resources/static/
RUN mvn -B -ntp -f backend/pom.xml package \
    && java -cp backend/target/classes:backend/target/test-classes logistics.inventory.InventoryTest

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY --from=backend /project/backend/target/logistics-backend-*.jar app.jar
COPY --from=router /build/route.exe out/route.exe
COPY route-engine/data/ route-engine/data/
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
