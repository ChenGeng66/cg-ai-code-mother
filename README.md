# cg-ai-code-mother

AI 代码生成平台（用户模块已按排期完成开发、联调与容器化部署）。

## 技术栈

- 后端：Spring Boot 4.2.1 / Java 21 / MySQL 8.0 / MyBatis-Plus 3.5.19 / Hutool 5.8.38 / Knife4j 5.0.0
- 前端：Vue 3.5 + TypeScript + Vite 8 + Pinia 4 + Vue Router 5 + Ant Design Vue 4.2.6 + axios

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `docs/` | 需求（`01`）、方案设计（`02`）、开发排期与验收（`03`） |
| `sql/01-user.sql` | 用户表建表脚本与初始管理员种子数据 |
| `src/` | 后端源码（`com.cg.cgaicodemother`） |
| `cg-ai-code-mother-fronted/` | 前端 Vue 项目（注意目录名是 fronted） |
| `Dockerfile` / `.dockerignore` | 后端多阶段构建镜像 |
| `docker-compose.yml` | MySQL + 后端 app 服务 + 持久化卷 |

## 快速开始

### 1. 启动 MySQL 与后端（Docker，推荐）

```bash
docker compose up -d --build
```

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

## 常用校验命令

```bash
# 后端编译
mvn -q compile

# 前端类型检查与构建
cd cg-ai-code-mother-fronted
npm run type-check
npm run build-only
```
