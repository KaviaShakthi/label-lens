# =====================================================================
# Label Lens production image: React build served by Spring Boot (single origin),
# Tesseract 5 for OCR, non-root user. Configure everything with environment variables.
# =====================================================================

# ---- 1. Frontend build ----
FROM node:22-alpine AS frontend
WORKDIR /app
COPY label_lens/label-lens-react/package*.json ./
RUN npm ci
COPY label_lens/label-lens-react/ ./
RUN npm run build

# ---- 2. Backend build (frontend bundled into static resources) ----
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /app
COPY label-lens-backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY label-lens-backend/src ./src
COPY --from=frontend /app/dist ./src/main/resources/static
RUN mvn -q -B -DskipTests package

# ---- 3. Runtime ----
FROM eclipse-temurin:21-jre-noble
RUN apt-get update \
 && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-eng \
 && LIB="$(find /usr/lib -name 'libtesseract.so.5*' | head -n 1)" && ln -sf "$LIB" "$(dirname "$LIB")/libtesseract.so" \
 && LEPT="$(find /usr/lib -name 'liblept.so.5*' | head -n 1)"; if [ -n "$LEPT" ]; then ln -sf "$LEPT" "$(dirname "$LEPT")/liblept.so"; fi \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --uid 10001 --home /app labellens
WORKDIR /app
COPY --from=backend /app/target/label-lens-backend-*.jar /app/app.jar
USER labellens
ENV SPRING_PROFILES_ACTIVE=prod \
    TESSDATA_PATH=/usr/share/tesseract-ocr/5/tessdata \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
