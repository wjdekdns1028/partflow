# 빌드 컨텍스트는 저장소 루트다.
FROM node:22-alpine AS build
WORKDIR /workspace
COPY frontend/world-3d/package.json frontend/world-3d/package-lock.json ./
RUN npm ci
COPY frontend/world-3d ./
# 브라우저가 붙을 주소. 비워 두면 코드의 기본값(localhost:8080, localhost:8081)을 쓴다.
ARG VITE_PARTFLOW_URL
ARG VITE_SIM_URL
RUN npm run build

# root가 아닌 계정으로 도는 nginx(8080 포트). 정적 파일만 내보낸다.
FROM nginxinc/nginx-unprivileged:1.29-alpine
COPY --from=build /workspace/dist /usr/share/nginx/html
EXPOSE 8080
