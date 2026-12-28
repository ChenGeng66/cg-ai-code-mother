# 工程项目构建镜像（方案 18 4.2）：node:20-alpine + 镜像构建期预装模板依赖
# 构建上下文为仓库根（需要复用模板 package.json 作为依赖唯一来源）：
#   docker compose build builder
FROM node:20-alpine

# 国内 npm 镜像源（仅镜像构建期生效，可按 ARG 覆盖）
ARG NPM_REGISTRY=https://registry.npmmirror.com
RUN npm config set registry ${NPM_REGISTRY}

WORKDIR /opt/vue-template

# 单独一层预装依赖：模板 package.json 不变时命中缓存，改依赖需重建镜像
COPY src/main/resources/templates/vue-project/package.json ./package.json
RUN npm install --no-audit --no-fund

# 构建服务实现（仅用 Node 内置模块，无第三方依赖）
COPY docker/builder/server.mjs /opt/builder/server.mjs

ENV NODE_ENV=production \
    PORT=3002 \
    TEMPLATE_NODE_MODULES=/opt/vue-template/node_modules \
    BUILD_ROOT=/tmp/builds \
    BUILD_TIMEOUT_MS=120000 \
    MAX_CONCURRENT=2

# /tmp/builds 归属 node 用户（运行期以非 root 运行）
RUN mkdir -p /tmp/builds && chown node:node /tmp/builds

USER node
EXPOSE 3002
CMD ["node", "/opt/builder/server.mjs"]
