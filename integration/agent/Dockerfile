# 永劫銀行の AI アシスタント（Claude・Anthropic の公式 SDK）
FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=8090
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
# 実行時は node だけを使う。同梱のパッケージマネージャー（npm・npx・corepack・yarn）は脆弱性の指摘が多く、使わないので消す。OS のパッケージも最新にする
RUN apk upgrade --no-cache \
 && rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-* \
      /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg
COPY src ./src
USER node
EXPOSE 8090
HEALTHCHECK --interval=10s --timeout=3s --retries=5 CMD wget -q -O /dev/null http://127.0.0.1:8090/live || exit 1
CMD ["node", "src/server.mjs"]
