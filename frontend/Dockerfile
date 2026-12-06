# ---- Build ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
# Rewrites to the Liberty API are resolved at build time
ARG BANK_API_ORIGIN=http://liberty:9080
ENV BANK_API_ORIGIN=${BANK_API_ORIGIN} NEXT_TELEMETRY_DISABLED=1
RUN npm run build

# ---- Runtime (standalone output) ----
FROM node:22-alpine
WORKDIR /app
# 実行時は node だけを使う。同梱のパッケージマネージャー（npm・npx・corepack・yarn）は脆弱性の指摘が多く、使わないので消す。OS のパッケージも最新にする
RUN apk upgrade --no-cache \
 && rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-* \
      /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3000 HOSTNAME=0.0.0.0
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static ./.next/static
# Static files such as the logo (public/logo.png)
COPY --from=build --chown=node:node /app/public ./public
USER node
EXPOSE 3000
CMD ["node", "server.js"]
