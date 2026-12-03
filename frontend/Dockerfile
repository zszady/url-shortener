# syntax=docker/dockerfile:1
# Build stage. Node major version must match frontend/.nvmrc. Lint and tests run in CI.
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Runtime stage: static files from dist/ served by nginx, which also proxies /api and short links to the backend.
FROM nginx:1.29-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
