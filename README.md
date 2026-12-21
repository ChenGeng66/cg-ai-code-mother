# cg-ai-code-mother

AI 代码生成平台（用户模块、AI 应用生成模块均已按排期完成开发、联调与容器化部署）。

## 技术栈

- 后端：Spring Boot 4.2.1 / Java 21 / MySQL 8.0 / MyBatis-Plus 3.5.19 / Hutool 5.8.38 / Knife4j 5.0.0 / LangChain4j 1.23.0-beta33（Boot4 starter）
- 前端：Vue 3.5 + TypeScript + Vite 8 + Pinia 4 + Vue Router 5 + Ant Design Vue 4.2.6 + axios
- AI 模型：DeepSeek（OpenAI 兼容协议，JSON Mode；默认 `deepseek-chat`，可通过 `AI_MODEL` 切换）

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `docs/` | 用户模块需求（01）/方案（02）/排期（03）；AI 模块需求（04）/方案（05）/排期（06） |
| `sql/01-user.sql` | 用户表建表脚本与初始管理员种子数据 |
| `sql/02-ai-app.sql` | AI 应用表建表脚本 |
| `src/` | 后端源码（`com.cg.cgaicodemother`） |
| `cg-ai-code-mother-fronted/` | 前端 Vue 项目（注意目录名是 fronted） |
| `Dockerfile` / `.dockerignore` | 后端多阶段构建镜像 |
| `docker-compose.yml` | MySQL + 后端 app 服务 + 持久化卷 |

## 快速开始

### 1. 启动 MySQL 与后端（Docker，推荐）

```bash
docker compose up -d --build
```

- 启动前在项目根目录准备 `.env`（已被 `.gitignore` 忽略），至少包含：`MYSQL_ROOT_PASSWORD`、`JWT_SECRET`、`DEEPSEEK_API_KEY`（AI 生成必填，见下文「配置 DeepSeek 密钥」）
- 后端接口前缀：`http://localhost:8123/api`
- 接口文档（Knife4j）：`http://localhost:8123/api/doc.html`
- 初始管理员：`admin / admin123`（首次启动由 `sql/01-user.sql` 自动写入）
- 数据卷：`mysql-data`（数据库）、`uploads-data`（头像文件，挂载到容器 `/app/uploads`）
- 端口说明：`docker-compose.yml` 将 MySQL 映射到宿主机 `3307`（避开本机可能占用的 3306）；容器内 app 通过服务名 `mysql:3306` 访问数据库。

### 2. 启动前端开发服务器

```bash
cd cg-ai-code-mother-fronted
npm install
npm run dev
```

访问 `http://localhost:5173`，Vite 已将 `/api` 代理到 `http://localhost:8123`。

### 3. 本机直接运行后端（可选）

先启动 MySQL 容器：`docker compose up -d mysql`，再执行：

```bash
mvn -DskipTests package
java -jar target/cg-ai-code-mother-0.0.1-SNAPSHOT.jar
```

本机 `application.yml` 的 datasource 指向 `localhost:3307/cg_ai_code_mother`；数据库密码、JWT 密钥均以配置文件 / 环境变量为准。

## 用户模块功能

- 公开：注册（账号 4~32 位字母数字下划线、密码 8~32 位、确认密码）、登录（JWT 有效期 7 天）
- 登录后：获取当前用户、注销（前端清 Token）、修改昵称/简介、上传头像（≤2MB，jpg/jpeg/png/webp/gif）
- 角色：`user`（普通用户）/ `admin`（管理员，最高权限；初始仅种子 `admin`）
- 管理员：用户列表搜索（账号/昵称关键词、角色筛选、分页）、删除普通用户（逻辑删除并释放原账号名；管理员不可删）

接口清单与错误码见 `docs/02-用户模块-方案设计.md`，验收清单见 `docs/03-用户模块-开发排期.md`。

## AI 应用生成模块

登录后用自然语言描述需求，AI（DeepSeek）生成原生 HTML/CSS/JS 代码，逐字打印并自动保存为应用。多用户各自独立、彼此不可见；不含公开分享。

- **生成**：`/app/generate`（SSE 流式，逐字打印真实代码）、`/app/{id}/modify`（覆盖式重生成，失败保留原代码）
- **管理**：`/app/list`、`/app/{id}`、`/app/{id}/preview`（内联 HTML 预览）、`/app/{id}/source`、`/app/{id}/rename`、`/app/{id}/delete`
- **存储**：代码落盘 `uploads/app-code/{userId}/{appId}/`，数据库只存元数据；预览/源码走鉴权接口，杜绝越权读取
- **前端页面**：`/app/generate`（新建）、`/app/list`（我的应用）、`/app/:id`（详情）

### 配置 DeepSeek 密钥（必填）

两种运行方式对应的配置位置：

| 运行方式 | 密钥配置位置 |
| --- | --- |
| Docker Compose（容器） | 项目根目录 `.env` 中 `DEEPSEEK_API_KEY=sk-...`，由 `docker-compose.yml` 注入容器环境变量 |
| 本机直接运行（IDE / `java -jar`） | 本地私有配置 `config/application.yml`（已被 `.gitignore` 忽略，不会提交） |

`config/application.yml` 示例：

```yaml
ai:
  api-key: sk-你的DeepSeek密钥
  model: deepseek-chat
```

- 环境变量 `DEEPSEEK_API_KEY` / `AI_MODEL` 优先级高于本地配置文件。
- 主配置 `src/main/resources/application.yml` 里只是环境变量占位符（`${DEEPSEEK_API_KEY:}`），**不要把明文密钥写进 `src/`**（会随仓库提交到 GitHub）。
- 若报"模型不存在"，把 `model` 改成 `deepseek-flash` 或 `deepseek-v4-pro`。
- 生成代码在 Docker 运行时落盘到容器 `/app/uploads/app-code/{userId}/{appId}/`，物理位置是命名卷 `uploads-data`（删除/重建容器不丢）；本机运行时在项目根目录 `./uploads/app-code/{userId}/{appId}/`。

详细方案见 `docs/05-AI应用生成模块-方案设计.md`，验收清单见 `docs/06-AI应用生成模块-开发排期.md`。

## 常用校验命令

```bash
# 后端编译
mvn -q compile

# 前端类型检查与构建
cd cg-ai-code-mother-fronted
npm run type-check
npm run build-only
```
