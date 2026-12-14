# Kreş sunucusu: çok aşamalı imaj. Repo kökünden derlenir:
#   docker build -f server/Dockerfile -t kres-server .
# Ayarlar ortam değişkenleriyle verilir (server/.env.example); imajda hiçbir sır yoktur.

FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
# Önce yalnızca Gradle dosyaları: bağımlılıklar ayrı katmanda önbelleğe alınır.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY shared/build.gradle.kts ./shared/
COPY server/build.gradle.kts ./server/
RUN chmod +x gradlew && ./gradlew --no-daemon -q -Pkres.jvmOnly=true :server:dependencies > /dev/null || true
COPY shared ./shared
COPY server ./server
RUN ./gradlew --no-daemon -Pkres.jvmOnly=true :server:buildFatJar

FROM eclipse-temurin:17-jre
# Root olmayan kullanıcı; dosya sistemi yazımı gerekmez (canlıda medya R2'de, veri PostgreSQL'de).
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --home /app kres
WORKDIR /app
COPY --from=build /src/server/build/libs/kres-server.jar ./kres-server.jar
USER kres
ENV APP_ENV=production \
    PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS http://localhost:8080/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/kres-server.jar"]
