# cg-ai-code-mother

AI 代码生成平台（用户模块、AI 应用生成模块、平台化应用模块、应用部署及工程项目生成模块均已按排期完成开发、联调与容器化部署）。

## 技术栈

- 后端：Spring Boot 4.2.1 / Java 21 / MySQL 8.0 / MyBatis-Plus 3.5.19 / Hutool 5.8.38 / Knife4j 5.0.0 / LangChain4j 1.23.0-beta33（Boot4 starter）
- 前端：Vue 3.5 + TypeScript + Vite 8 + Pinia 4 + Vue Router 5 + Ant Design Vue 4.2.6 + axios
- AI 模型：DeepSeek（OpenAI 兼容协议，JSON Mode；默认 `deepseek-chat`，可通过 `AI_MODEL` 切换）

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `docs/` | 用户模块需求（01）/方案（02）/排期（03）；AI 模块需求（04）/方案（05）/排期（06）；应用模块需求（07）/生成方案（08）/生成排期（09）/部署方案（10）/部署排期（11）；工程项目生成需求（17）/方案（18）/排期（19） |
| `sql/01-user.sql` | 用户表建表脚本与初始管理员种子数据 |
| `sql/02-ai-app.sql` | 旧 AI 应用表建表脚本 |
| `sql/03-app.sql` | 平台化 app 表（含 `generated` 标记与构建状态字段） |
| `sql/04-chat-message.sql` | 应用对话消息表（含 `toolCalls` 工具轨迹） |
| `sql/06-project-generation-upgrade.sql` | 既有库升级脚本：补 `app.buildStatus/buildTime/buildError` 与 `chat_message.toolCalls` |
| `src/` | 后端源码（`com.cg.cgaicodemother`） |
| `cg-ai-code-mother-fronted/` | 前端 Vue 项目（注意目录名是 fronted） |
| `Dockerfile` / `.dockerignore` | 后端多阶段构建镜像 |
| `docker/builder/` | 工程项目构建服务（Node 镜像，预装 Vue 3 + Vite 依赖） |
| `docker-compose.yml` | MySQL + Redis + 后端 app + builder + deploy-nginx |

## 快速开始

### 1. 启动 MySQL 与后端（Docker，推荐）

```bash
docker compose up -d --build
```

- 启动前在项目根目录准备 `.env`（已被 `.gitignore` 忽略），至少包含：`MYSQL_ROOT_PASSWORD`、`JWT_SECRET`、`DEEPSEEK_API_KEY`（AI 生成必填，见下文「配置 DeepSeek 密钥」）、`PREVIEW_SECRET`（工程项目构建产物预览签名密钥，可用随机长字符串）
- 后端接口前缀：`http://localhost:8123/api`
- 接口文档（Knife4j）：`http://localhost:8123/api/doc.html`
- 初始管理员：`admin / admin123`（首次启动由 `sql/01-user.sql` 自动写入）
- 数据卷：`mysql-data`（数据库）、`uploads-data`（头像、应用代码、工程源码、构建产物、部署副本，挂载到容器 `/app/uploads`）
- 端口说明：`docker-compose.yml` 将 MySQL 映射到宿主机 `3307`（避开本机可能占用的 3306）、后端 `8124`（容器内 8123）、部署站点 `8090`、工程构建产物预览 `8125`；容器内 app 通过服务名 `mysql:3306` 访问数据库。
- 容器说明：`builder` 是独立 Node 构建服务（`node:20-alpine`，仅加入 `internal: true` 的 `build-net` 网络，无端口映射、无密钥、无 uploads 卷；镜像构建期已预装 Vue 3 + Vite 依赖并可使用国内 npm 镜像源，运行期不访问外网、不执行 `npm install`）。
- 既有库升级：执行 `sql/06-project-generation-upgrade.sql`（非幂等，重复执行报错属预期）。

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

## 平台化应用模块（新链路）

从单机代码生成工具升级为平台：主页输入提示词即创建应用（入库），拿到 appId 后进入对话页，系统用初始提示词自动与 AI 对话生成网站，生成后可实时预览、继续用自然语言优化。**新链路与上面的旧 AI 模块并存、互不干扰**（旧 `ai_app` 链路零侵入保留）。

- **创建/管理**：`POST /app/manage/create`（initPrompt 必填）、`/app/manage/update/{id}`、`/app/manage/delete/{id}`、`/app/manage/detail/{id}`、`/app/manage/list`、`/app/manage/featured`（每页 ≤20）；管理员端 `/admin/app/**`
- **统一生成**：`POST /app/chat/gen-code`（SSE 流式，请求 `{appId, message}`；前端不区分首次/继续，后端按 `app.generated` 判断，首次可用 initPrompt 兜底）
- **对话历史**：`GET /app/chat/{appId}/messages`（按 id 正序，每轮落 user + assistant 两条）
- **预览/源码**：`GET /app/manage/{appId}/preview`（内联 HTML）、`/app/manage/{appId}/source`（原始文件），均需归属校验
- **存储**：代码落盘 `uploads/app-code/{codeGenType}_{appId}/`（如 `single_1`、`multi_2`），目录由 appId 查 codeGenType 推导、不入库；删除应用联动清理目录与对话记录
- **应用部署**：`POST /app/deploy/{appId}/deploy`（异步，返回 `DEPLOYING`，轮询 `/status` 至 `DEPLOYED`/`FAILED`）、`POST /app/deploy/{appId}/offline`、`GET /app/deploy/{appId}/status`；管理员强制下线 `POST /admin/app/{appId}/offline`；部署副本落盘 `uploads/deploy/{deployKey}/`（从 `app-code/{codeGenType}_{appId}/` 原子复制），由独立 `deploy-nginx` 容器（宿主机 **8090**）免登录静态托管，访问 `http://localhost:8090/{deployKey}/`；与主站 8124 不同源隔离 token，nginx root 只指向 `deploy/`，`app-code/` 源码不可达。部署状态 4 态：`NOT_DEPLOYED / DEPLOYING / DEPLOYED / FAILED`（`app.deployStatus`）
- **前端页面**：`/`（创建入口）、`/app/chat/:id`（对话页：消息列表 + 逐字代码 + iframe 预览 + 部署按钮/状态/访问链接/下线）

> 部署形态：独立 nginx 容器 + 独立端口（8090），与主站不同源以防 token 泄露。详见 `docs/10`。新链路代码目录 `app-code/{codeGenType}_{appId}/` 与旧链路 `app-code/{userId}/{appId}/` 并存，互不干扰。既有库升级需手动补 `app.deployStatus` 字段（见 `docs/10` 12.4）。

需求见 `docs/07-应用模块-需求.md`，生成方案（含实现记录）见 `docs/08-应用模块-方案设计.md`、生成排期见 `docs/09-应用模块-开发排期.md`；**部署方案（含实现记录）见 `docs/10-应用部署-方案设计.md`、部署排期见 `docs/11-应用部署-开发排期.md`（已完成）**。

## 工程项目生成模块（Vue 3 + Vite）

创建应用时只需输入需求，服务端按 `initPrompt` 自动判定形态（`AppGenerationTypeInferrer`：命中后台/管理系统/登录权限/多页面等信号或 ≥2 个功能模块词 → `vue` 工程项目；需求较长或要求多文件 → `multi`；其余 → `single`；`codeGenType` 仍可显式传入覆盖）。判定为 `vue` 后，AI 通过 LangChain4j 工具调用（`list_files / read_file / write_file / edit_file(支持 replace_all 批量替换) / delete_file`）逐文件搭建 Vue 3 + Vite 工程；继续修改遵循最小改动原则：优先用 `edit_file` 局部替换，**主题色集中在 `src/styles/base.css` 的 `:root` CSS 变量**（模板与首次生成提示词均已约束），改配色只动变量、不重写页面；前端只流式展示计划文本与生成状态（**不向用户展示工具调用次数/明细**，工具轨迹仅落库供管理与排查），不展示代码正文。保存后自动调用 builder 容器执行 `npm run build`，构建产物由独立预览服务托管（签名短期 URL），可部署到 8090。

- **统一生成**：`POST /app/chat/gen-code`（SSE 扩展 `text` / `tool` 事件；`result` 增 `codeGenType/fileCount/buildStatus`；构建中再次生成返回 `40903`）
- **构建接口**（`/app/build`，均需登录 + 应用归属）：`GET /{appId}/status`、`POST /{appId}/build`、`GET /{appId}/log?offset=`（增量日志，单次 ≤64K 字符）、`GET /{appId}/preview`（返回签名预览地址 `http://localhost:8125/p/{appId}/{token}/`）
- **预览服务**：后端内嵌 JDK HttpServer 监听 `8125`（`PREVIEW_PORT` / `PREVIEW_PUBLIC_BASE_URL` / `PREVIEW_SECRET` 可覆盖），token 绑定 `appId + buildTime` 并有过期时间，仅 `buildStatus=SUCCESS` 可访问，`index.html no-cache`、`assets/* immutable`
- **部署**：仅 `buildStatus=SUCCESS` 可部署（否则 `40012`）；发布 `build/{appId}/dist` 构建产物到 `deploy/{deployKey}/`，沿用 8090 nginx（`base:'./'` + hash 路由无需改 nginx）
- **存储**：工程源码 `uploads/app-code/vue_{appId}/`；构建产物与日志 `uploads/build/{appId}/`；临时目录 `uploads/tmp/`
- **错误码**：`40012` 构建未就绪、`40903` 构建中互斥、`50014` 构建服务异常、`50015` 工程生成失败
- **前端页面**：`/app/project/:id`（工程工作台：左侧对话 + 工具时间线；右侧「预览 / 源码 / 构建日志」标签页；顶栏重新构建、部署/重新部署、下线、应用详情）；首页无形态选择（服务端自动判定，按返回的 `codeGenType` 跳转工作台或对话页）；`/app/chat/:id` 加载到 `vue` 类型会自动跳转工作台

需求见 `docs/17-工程项目生成-需求.md`，方案见 `docs/18-工程项目生成-方案设计.md`，排期见 `docs/19-工程项目生成-开发排期.md`。

## 常用校验命令

```bash
# 后端编译
mvn -q compile

# 前端类型检查与构建
cd cg-ai-code-mother-fronted
npm run type-check
npm run build-only
```
