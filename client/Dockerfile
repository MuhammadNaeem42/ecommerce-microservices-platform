# syntax=docker/dockerfile:1

# ---- build the single-page app ----
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
# The store name is baked into the page title and header.
ARG VITE_STORE_NAME=Storefront
ENV VITE_STORE_NAME=$VITE_STORE_NAME
RUN npm run build

# ---- serve it, and proxy /api/* to the services ----
FROM nginx:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -q --spider http://127.0.0.1/ || exit 1
