FROM node:22-bookworm-slim AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build && node scripts/verify-production-headers.mjs

FROM nginx:stable-alpine
COPY --from=build /src/dist /usr/share/nginx/html
RUN rm -f /usr/share/nginx/html/_headers /usr/share/nginx/html/_routes.json
HEALTHCHECK --interval=30s --timeout=3s CMD wget -q -O /dev/null http://127.0.0.1/healthz || exit 1
