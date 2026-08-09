# =============================================================================
# Dockerfile DUNG CHUNG cho ca 5 dich vu Java (api-gateway, identity-service,
# residence-service, access-service, billing-service).
#
# Chon module bang build arg MODULE, vi du:
#   docker build --build-arg MODULE=identity-service -t srp/identity-service ./backend
#
# Ly do mot file: cac module co cung cach build (Maven multi-module) va cung
# runtime (JRE 21) — Muc 3.2 nguyen tac 6 "Tiet che ha tang".
# =============================================================================

# --- Stage 1: build bang Maven + JDK 21 --------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /workspace

COPY . .

# -pl <module> -am: build dung module can va cac module no phu thuoc (common-lib)
RUN mvn -B -pl ${MODULE} -am -DskipTests package

# --- Stage 2: runtime chi can JRE --------------------------------------------
FROM eclipse-temurin:21-jre-alpine
ARG MODULE
WORKDIR /app

COPY --from=build /workspace/${MODULE}/target/*.jar app.jar

# Muc 10.2: gioi han heap cho may phat trien 8-16GB RAM
ENV JAVA_OPTS="-Xmx256m -XX:+UseSerialGC"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
