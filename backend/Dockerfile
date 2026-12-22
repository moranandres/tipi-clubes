ARG IMAGEN_JDK=eclipse-temurin:17.0.21.1_2-jdk-jammy@sha256:163b4478e9f04b27dfa6e0c598fe27727b7bf79b75acd2638cff9d264c258735
ARG IMAGEN_JRE=eclipse-temurin:17.0.21.1_2-jre-jammy@sha256:5a08413e590b6e5a47435cd77447bd965c76317a627dcc9b8239a43db5bde096

FROM ${IMAGEN_JDK} AS construccion
WORKDIR /fuente
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package && cp target/tipi-backend-*.jar /fuente/aplicacion.jar

FROM ${IMAGEN_JRE}
ARG PG_DUMP_MINIMO=16.16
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
    && /usr/lib/postgresql/16/bin/pg_dump --version \
    && instalado="$(/usr/lib/postgresql/16/bin/pg_dump --version | sed -E 's/^pg_dump \(PostgreSQL\) ([0-9.]+).*$/\1/')" \
    && { dpkg --compare-versions "$instalado" ge "$PG_DUMP_MINIMO" \
        || { echo "pg_dump $instalado es menor que el mínimo exigido $PG_DUMP_MINIMO" >&2; exit 1; }; }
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
