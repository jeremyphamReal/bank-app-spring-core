# BƯỚC 1: Build code bằng Maven
FROM maven:3.9.6-eclipse-temurin-21 AS build
WORKDIR /app
# Copy file pom.xml và tải dependencies trước (để tận dụng cache của Docker)
COPY pom.xml .
RUN mvn dependency:go-offline -B
# Copy toàn bộ source code và build
COPY src ./src
RUN mvn clean package -DskipTests

# BƯỚC 2: Chạy file .jar
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Copy file jar từ Bước 1 sang
COPY --from=build /app/target/*.jar app.jar
# Múi giờ Việt Nam: hạn mức chuyển tiền theo ngày reset lúc 0h giờ VN, thời gian giao dịch/log theo giờ VN.
# Java dùng dữ liệu múi giờ có sẵn trong JDK nên không cần cài tzdata. Có thể đổi bằng biến TZ khi chạy.
ENV TZ=Asia/Ho_Chi_Minh
# Mở cổng 9000 (hoặc cổng bạn đang dùng)
EXPOSE 9000
# Lệnh chạy app
ENTRYPOINT ["java", "-jar", "app.jar"]