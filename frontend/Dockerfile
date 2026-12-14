# 第一阶段：Node 22 构建前端生产静态产物（base=/ui）
FROM node:22-alpine AS builder

WORKDIR /build

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

# 第二阶段：Nginx 托管前端 SPA 并同源反代 /api 至后端
FROM nginx:1.27-alpine

RUN rm -rf /usr/share/nginx/html/* && mkdir -p /usr/share/nginx/html/ui

COPY --from=builder /build/dist /usr/share/nginx/html/ui
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1/healthz >/dev/null 2>&1 || exit 1
