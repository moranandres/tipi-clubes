ARG IMAGEN_NODE=node:24.24.0-alpine3.25@sha256:deb5d6677935319519001805859a80efb24b45a7e9e291f574809f3b938eba6f

FROM ${IMAGEN_NODE} AS dependencias
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

FROM ${IMAGEN_NODE} AS construccion
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
ARG FRONTEND_BASE_URL
COPY --from=dependencias /app/node_modules ./node_modules
COPY . .
RUN mkdir -p public && npm run build

FROM ${IMAGEN_NODE}
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0 \
    TZ=America/Guayaquil
RUN apk add --no-cache tzdata && addgroup -S tipi && adduser -S -G tipi tipi
COPY --from=construccion --chown=tipi:tipi /app/public ./public
COPY --from=construccion --chown=tipi:tipi /app/.next/standalone ./
COPY --from=construccion --chown=tipi:tipi /app/.next/static ./.next/static
USER tipi
EXPOSE 3000
CMD ["node", "server.js"]
