# Dockerfile rieng cua api-gateway.
#
# LUU Y VE BUILD CONTEXT: context la thu muc `backend/`, KHONG phai thu muc nay.
# Ly do: day la Maven multi-module — buoc build can POM cha (backend/pom.xml) va
# module common-lib, ca hai nam ngoai thu muc service. Moi lenh COPY duoi day vi
# vay deu tinh tu `backend/`. Compose khai bao:
#     build: { context: ./backend, dockerfile: api-gateway/Dockerfile }
# Build tay:
#     docker build -f backend/api-gateway/Dockerfile -t srp/api-gateway ./backend

# --- Stage 1: build bang Maven + JDK 21 --------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
# -am: keo theo POM cha va cac module ma api-gateway phu thuoc
RUN mvn -B -pl api-gateway -am -DskipTests package

# --- Stage 2: runtime chi can JRE --------------------------------------------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/api-gateway/target/*.jar app.jar

# Muc 10.2: gioi han heap cho may phat trien 8-16GB RAM
ENV JAVA_OPTS="-Xmx256m -XX:+UseSerialGC"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
