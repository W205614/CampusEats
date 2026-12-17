FROM node:24.22.3-bookworm-slim@sha256:873f586f3794f52281bd039bf02c048a0be08fde619338f9941bad1eb6b34530 AS build
WORKDIR /workspace
COPY frontend/admin/package*.json frontend/admin/
COPY frontend/admin/tooling frontend/admin/tooling
COPY frontend/client/package*.json frontend/client/
COPY frontend/client/tooling frontend/client/tooling
RUN --mount=type=cache,target=/root/.npm cd frontend/admin \
    && npm ci --no-audit --no-fund --prefer-offline \
      --maxsockets=5 --fetch-retries=2 --fetch-timeout=120000
RUN --mount=type=cache,target=/root/.npm cd frontend/client \
    && npm ci --no-audit --no-fund --prefer-offline \
      --maxsockets=5 --fetch-retries=2 --fetch-timeout=120000 --include=optional
COPY frontend/contracts frontend/contracts
COPY frontend/admin frontend/admin
COPY frontend/client frontend/client
COPY scripts/vite-demo-image.mts scripts/vite-demo-image.mts
RUN cd frontend/admin && npm run test:toolchain && npm run build
RUN cd frontend/client && npm run test:toolchain && npm run typecheck && npm run build:h5 && npm run build:mp-weixin

FROM nginx:1.30.9-alpine3.24-slim@sha256:42e4bf30f03dc544d9e7d5e3c09bb8eb7dea1e72f6892c9f828474c8d8e2ec84 AS runtime
ARG RUNTIME_REFRESH=initial
# Alpine also publishes an nginx package with the same version and a different directory layout.
RUN test -n "$RUNTIME_REFRESH" && for attempt in 1 2 3; do \
      apk upgrade --no-cache --ignore nginx && exit 0; \
      [ "$attempt" = 3 ] && exit 1; \
      sleep 2; \
    done
ARG SOURCE_REVISION=unknown
LABEL org.opencontainers.image.revision=$SOURCE_REVISION
LABEL org.opencontainers.image.source="https://github.com/WangJinyangX/CampusEats"
LABEL org.opencontainers.image.licenses="MIT"
COPY --from=build /workspace/frontend/admin/dist /usr/share/nginx/html/admin
COPY --from=build /workspace/frontend/client/dist/build/h5 /usr/share/nginx/html/app
COPY deploy/nginx.conf /etc/nginx/conf.d/default.conf
COPY deploy/proxy-headers.conf /etc/nginx/campus-proxy-headers.conf
COPY deploy/dish.svg /usr/share/nginx/html/demo-images/dish.svg
COPY LICENSE /usr/share/nginx/html/LICENSE
