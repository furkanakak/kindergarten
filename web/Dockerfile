# Web (Veli Uygulaması, Kurum Paneli, Platform Yönetimi): Next.js standalone imajı. web/ klasöründen derlenir:
#   docker build -t kres-web --build-arg NEXT_PUBLIC_APP_NAME=Kreş .
# API_BASE_URL çalışırken verilir (sunucu tarafı); NEXT_PUBLIC_* değerleri derlemede sayfalara gömülür.

FROM node:24-slim AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
ARG NEXT_PUBLIC_APP_NAME=Kreş
ARG NEXT_PUBLIC_ORGANIZATION_ID=
ENV NEXT_PUBLIC_APP_NAME=$NEXT_PUBLIC_APP_NAME \
    NEXT_PUBLIC_ORGANIZATION_ID=$NEXT_PUBLIC_ORGANIZATION_ID \
    NEXT_TELEMETRY_DISABLED=1
RUN npm run build

FROM node:24-slim
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static ./.next/static
COPY --from=build --chown=node:node /app/public ./public
USER node
EXPOSE 3000
CMD ["node", "server.js"]
