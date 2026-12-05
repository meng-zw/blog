# PostgreSQL 全新部署 Implementation Plan

> **For agentic workers:** Use superpowers:subagent-driven-development or superpowers:executing-plans. Track each step below.

**Goal:** 从空卷启动完整博客，支持本地或 R2 媒体。

**Architecture:** Flyway 是唯一初始化入口。数据库保存稳定媒体 ID 和对象位置，Compose 编排 PostgreSQL、API 和 Web。

**Tech Stack:** PostgreSQL 16、Spring Boot、Flyway、Testcontainers、Docker Compose。

**Spec:** docs/superpowers/specs/2026-12-04-postgresql-deployment-design.md

## Global Constraints

新数据库独立部署，保留原 MySQL 实例。保留公开访问和管理员写权限。部署凭据由环境注入。

## Review Focus

重点覆盖重复启动种子重复、多字节对象键唯一性、并发引用与删除、切换默认提供方后的旧图，以及备份恢复目标隔离。

### 1. PostgreSQL 基线和业务查询

- [ ] 在 blog-backend/src/test/java/com/blog/support 中将容器基类改为 PostgreSQLContainer，迁移现有并发、发布、搜索、专题和媒体测试。把旧版本升级断言改为从空库迁移两次后校验种子数、约束和历史记录。
- [ ] 在 blog-backend/pom.xml 和 application-dev.yml、application-prod.yml 切换 JDBC、Flyway 和测试驱动。在 db/migration/V1__baseline.sql 汇总最终表结构、索引及种子。移出 V14.1 Java 回填和旧 SQL。
- [ ] 核对实体类型以及 SearchRepository、CategoryRepository、TagRepository 的原生查询。在真实 PostgreSQL 上验证唯一启用管理员、长 UTF-8 对象位置、外键删除行为和排序。
- [ ] 运行后端 mvn verify，记录集成测试实际执行数。

### 2. 本地和 R2 媒体

- [ ] 核对 ObjectStorageRegistry 与 LocalObjectStorage、R2ObjectStorage。集成测试先上传本地文件，再切换默认提供方，断言旧媒体按记录的 provider 与 bucket 读取。
- [ ] 校验头像、Markdown 图片、公开附件以及 R2 签名请求，保持适配器可扩展。真实桶联调单列验证结果。

### 3. 部署与恢复

- [ ] 更新 docker-compose.yml、两端 Dockerfile、.env.example 和 README。默认启动数据库，持久化数据库及本地媒体卷，按健康检查顺序启动；核对 API 镜像内健康检查工具。
- [ ] 将 scripts/backup.sh、scripts/restore.sh 及 scripts/tests 对应校验切换为 PostgreSQL，核对归档与目标库后再允许恢复。
- [ ] 在独立 Compose 项目中验证配置、空卷启动、管理员登录、文章插图上传和匿名下载。重启后核对种子与媒体，向独立目标恢复备份并比对记录。按任务分批提交。
