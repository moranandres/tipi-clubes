FROM eclipse-temurin:17-jdk-jammy AS construccion
WORKDIR /fuente
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package && cp target/tipi-backend-*.jar /fuente/aplicacion.jar

FROM eclipse-temurin:17-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && install -d /usr/share/postgresql-common/pgdg \
    && curl -fsSL -o /usr/share/postgresql-common/pgdg/apt.postgresql.org.asc https://www.postgresql.org/media/keys/ACCC4CF8.asc \
    && echo "deb [signed-by=/usr/share/postgresql-common/pgdg/apt.postgresql.org.asc] https://apt.postgresql.org/pub/repos/apt jammy-pgdg main" \
        > /etc/apt/sources.list.d/pgdg.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends postgresql-client-16 \
    && apt-get purge -y --auto-remove curl \
    && rm -rf /var/lib/apt/lists/* \
    && /usr/lib/postgresql/16/bin/pg_dump --version
RUN groupadd --system tipi && useradd --system --gid tipi --home-dir /app --shell /usr/sbin/nologin tipi \
    && mkdir -p /app /var/lib/tipi/archivos /var/lib/tipi/respaldos \
    && chown -R tipi:tipi /app /var/lib/tipi \
    && chmod 700 /var/lib/tipi/respaldos
WORKDIR /app
COPY --from=construccion --chown=tipi:tipi /fuente/aplicacion.jar /app/aplicacion.jar
USER tipi
ENV SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=8080 \
    APP_STORAGE_DIR=/var/lib/tipi/archivos \
    RESPALDO_DIR=/var/lib/tipi/respaldos \
    RESPALDO_PG_DUMP=/usr/lib/postgresql/16/bin/pg_dump \
    RESPALDO_PG_RESTORE=/usr/lib/postgresql/16/bin/pg_restore \
    TZ=America/Guayaquil \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.security.egd=file:/dev/./urandom"
VOLUME ["/var/lib/tipi/archivos", "/var/lib/tipi/respaldos"]
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/aplicacion.jar"]
