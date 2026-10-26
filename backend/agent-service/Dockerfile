# Dockerfile rieng cua agent-service (Tro ly AI).
#
# LUU Y VE BUILD CONTEXT: context la thu muc `backend/`, KHONG phai thu muc nay
# (Maven multi-module can POM cha). Compose khai bao:
#     build: { context: ./backend, dockerfile: agent-service/Dockerfile }
# Build tay:
#     docker build -f backend/agent-service/Dockerfile -t srp/agent-service ./backend

# --- Stage 1: build bang Maven + JDK 21 --------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN mvn -B -pl agent-service -am -DskipTests package

# --- Stage 2: runtime chi can JRE --------------------------------------------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/agent-service/target/*.jar app.jar

# Muc 10.2: gioi han heap cho may phat trien 8-16GB RAM
ENV JAVA_OPTS="-Xmx256m -XX:+UseSerialGC"
EXPOSE 8085
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
