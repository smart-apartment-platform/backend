# Dockerfile rieng cua access-service.
#
# LUU Y VE BUILD CONTEXT: context la thu muc `backend/`, KHONG phai thu muc nay.
# Ly do: day la Maven multi-module — buoc build can POM cha (backend/pom.xml) va
# module common-lib, ca hai nam ngoai thu muc service. Moi lenh COPY duoi day vi
# vay deu tinh tu `backend/`. Compose khai bao:
#     build: { context: ./backend, dockerfile: access-service/Dockerfile }
# Build tay:
#     docker build -f backend/access-service/Dockerfile -t srp/access-service ./backend

# --- Stage 1: build bang Maven + JDK 21 --------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
# -am: keo theo POM cha va common-lib (outbox, DTO su kien)
RUN mvn -B -pl access-service -am -DskipTests package

# --- Stage 2: runtime chi can JRE --------------------------------------------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/access-service/target/*.jar app.jar

# Muc 10.2: gioi han heap cho may phat trien 8-16GB RAM
# Day la dich vu tren duong di cua cong (muc 4.1) — neu sau nay do tre tang thi
# xem lai truoc tien o day chu khong phai o cac dich vu khac.
ENV JAVA_OPTS="-Xmx256m -XX:+UseSerialGC"
EXPOSE 8083
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
