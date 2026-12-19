# Game 108 — ilova konteyneri. Jar'ni deploy/toplam.py yig'ib, shu papkaga game108.jar qilib qo'yadi.
FROM eclipse-temurin:21-jre

ENV TZ=Asia/Tashkent \
    JAVA_TOOL_OPTIONS="-Xms128m -Xmx512m -XX:+ExitOnOutOfMemoryError"

RUN useradd --system --uid 10108 --home-dir /app game108
WORKDIR /app
COPY game108.jar /app/game108.jar
USER game108

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/game108.jar"]
