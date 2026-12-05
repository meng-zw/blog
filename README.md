# 小M的个人博客

一个面向公开阅读的个人博客：展示个人经历与思考，发布文章、随笔、专题，并整理常用提效工具。
访客无需创建账号或登录；只有站点管理员可以进入后台维护内容。评论功能暂未开放。

## 技术栈

- 前端：Vue 3、TypeScript、Vite、Vue Router、Pinia、Element Plus、Vditor
- 后端：Spring Boot 3.5、Java 21、Spring Data JPA、Spring Security、Flyway
- 数据库：PostgreSQL 16
- 内容：Markdown 服务端渲染与 HTML 白名单清洗
- 认证：单管理员服务端 Session、CSRF 防护与登录限流

## 功能边界

- 公开页面：首页、文章与随笔、专题、工具、搜索、关于、站点地图
- 管理后台：文章、专题、分类与标签、工具、媒体、站点资料和管理员密码
- 不提供访客账号、公开写作入口及社区互动能力
- 媒体只通过后台上传；默认使用持久化 Local 目录，也可切换 Cloudflare R2 或 Cloudreve

## Docker 快速部署

复制 `.env.example` 为 `.env`，填写独立的 `POSTGRES_PASSWORD` 和 `BLOG_ADMIN_PASSWORD`，然后运行：

```bash
docker compose up -d --build --wait
```

打开 http://localhost:8080 ，后台入口为 `/admin/login`。默认使用本地媒体卷。完整 PostgreSQL 建表和种子脚本见 [V1 基线](blog-backend/src/main/resources/db/migration/V1__baseline.sql)，首次启动由 Flyway 自动执行。公网部署请将 `PUBLIC_BASE_URL` 改为 HTTPS 域名并开启安全 Cookie。

## 本地开发

### 环境要求

- JDK 21+
- Maven 3.9+
- Node.js 20+
- PostgreSQL 16

### 后端

开发配置默认连接本机 `blog` 数据库。请通过环境或本地配置提供数据库凭据，并为首次启动
设置管理员引导变量；不要将密钥提交到仓库。

```bash
cd blog-backend
export BLOG_ADMIN_USERNAME=<admin-name>
export BLOG_ADMIN_PASSWORD=<strong-password>
mvn spring-boot:run
```

默认 API 地址为 `http://localhost:8081/api`，健康检查位于 Actuator 内部端点。

### 前端

```bash
cd blog-frontend
npm ci
npm run dev
```

默认页面地址为 `http://localhost:5173`。开发代理配置见 `blog-frontend/vite.config.ts`。

## 验证

```bash
cd blog-backend
mvn test
mvn package -DskipTests

# CI / 发布门禁：Docker 不可用时必须失败，禁止把集成测试跳过当成通过
mvn -Dblog.requireDockerTests=true test

cd ../blog-frontend
npm run test:run
npm run typecheck
npm run build
npm run lint:legacy-routes
```

依赖 Docker 的 PostgreSQL 集成测试应在具备 Docker 的 CI 或发布环境使用上述强制门禁运行；也可设置
`BLOG_REQUIRE_DOCKER_TESTS=true`。本地默认允许缺少 Docker 时跳过。本项目使用全新 PostgreSQL 数据库。

## Docker 部署

新服务器只需安装 Docker Compose 插件，然后复制 `.env.example` 为 `.env`，设置数据库密码、管理员账号、
`PUBLIC_BASE_URL` 与所需的媒体存储变量。默认 Compose 会启动 PostgreSQL、API 和 Web，数据库与 Local 媒体
分别保存到 `postgres-data`、`media-data` 命名卷中。

```bash
cp .env.example .env
# 编辑 .env，至少替换所有 CHANGE_ME_* 值
docker compose pull
docker compose up -d
docker compose ps
```

### Cloudreve 媒体部署

使用 Cloudreve 时，复制专用模板而不是默认的 Local 模板：

```bash
cp .env.cloudreve.example .env
# 编辑 .env，替换所有 CHANGE_ME_* 值
docker compose pull
docker compose up -d
```

在 Cloudreve 创建专用 OAuth 应用后，必须将 `.env` 的
`BLOG_MEDIA_CLOUDREVE_REDIRECT_URI` 原样登记为 Redirect URI，并为授权用户授予
`openid profile offline_access Files.Write` scope 与 `/blog` 目录的读写权限。完成启动后，以管理员身份打开
“媒体设置”并连接 Cloudreve。不要把 Client Secret、Token 加密密钥、授权码或 Token 写入仓库、镜像或日志。
完整配置与外部联调检查见 [Cloudreve 媒体运行手册](docs/cloudreve-media.md)。

公网镜像位于 `crpi-p853hywlwywfu2no.cn-hangzhou.personal.cr.aliyuncs.com/mengzw/my-storehouse`：
API 使用 `api-<版本>` 标签，Web 使用 `web-<版本>` 标签。把 `.env` 中的 `BLOG_IMAGE_TAG` 设为同一版本即可回退或升级。

从源码构建本地镜像时使用：

```bash
docker compose -f docker-compose.yml -f docker-compose.build.yml up --build
```

发布镜像时，在安装 Docker 的 Windows 机器运行：

```powershell
.\scripts\publish-images.ps1 -Version 2026.08.28
```

脚本会交互式请求阿里云镜像仓库密码，构建并推送 `api-2026.08.28`、`web-2026.08.28`，同时更新 `api-latest`、`web-latest`。

## 配置

主要环境变量：

- `BLOG_PUBLIC_BASE_URL`：公开站点根地址
- `BLOG_MEDIA_PROVIDER`：`local`（默认）、`r2` 或 `cloudreve`；只决定新上传位置，历史对象仍按记录的 provider 读取
- `BLOG_MEDIA_LOCAL_DIRECTORY`：Local 媒体存储目录
- `BLOG_MEDIA_R2_*`：R2 仅由 API 读取的账户、桶、S3 endpoint 与公开域名变量
- `BLOG_MEDIA_CLOUDREVE_*` / `BLOG_MEDIA_TOKEN_ENCRYPTION_KEY`：Cloudreve OAuth、文件空间、反向代理 API/回调路径和 Token 加密配置，仅注入 API 容器
- `MEDIA_UPLOAD_ORIGIN` / `MEDIA_PUBLIC_ORIGINS`：Web 容器 CSP 使用的精确 HTTPS R2 上传与图片 origin
- `BLOG_MEDIA_UPLOAD_PLAN_RATE_LIMIT_*`：单实例上传计划限流参数（多 API 节点需替换为共享限流器）
- `BLOG_ADMIN_USERNAME`：首次启动时创建的管理员用户名
- `BLOG_ADMIN_PASSWORD`：首次启动时创建的管理员密码
- `BLOG_ADMIN_DISPLAY_NAME`：管理员显示名，默认“小M”

生产部署必须使用独立密钥管理和最小权限数据库账号，并由反向代理终止 HTTPS。R2 桶、最小权限
API Token、CORS、密钥轮换、对象迁移和回退见 [媒体存储运行手册](docs/media-storage.md)；Cloudreve
OAuth 应用、回调、最小 scope、Token 加密密钥与联调门禁见 [Cloudreve 媒体运行手册](docs/cloudreve-media.md)。
容器、代理及 CI 配置在发布验收任务中统一固化。
