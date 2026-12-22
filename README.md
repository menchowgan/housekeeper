# Housekeeper 家庭物品管理

按 [开发文档](development.md) 完成第一阶段初始化。当前首页仅显示后端连接状态。

## 本地启动

使用 Node.js 24、npm、JDK 21 或更高版本、Maven 3.9 和 Docker Compose v2。在项目根目录启动本地依赖和后端。

```sh
docker compose up -d
cd backend
mvn spring-boot:run
```

另开终端从根目录启动前端。

```sh
cd frontend
npm ci
npm run dev
```

打开 Vite 输出的地址（默认 http://localhost:5173）。开发服务器把 /api 转发到本机 8080 端口。

- /api/health/liveness 检查 Spring Boot 是否运行。
- /api/health 检查包括 MySQL 和 Redis 在内的整体状态。首次启动需等待 MySQL 初始化。

Compose 仅用于本地开发。MySQL 和 Redis 分别绑定本机 13306 和 16379 端口。默认数据库账号和连接参数仅供本地使用，部署前需替换。可通过环境变量 DB_URL、DB_USER、DB_PASSWORD、REDIS_HOST、REDIS_PORT 配置后端。MySQL 用户和密码在空数据卷首次初始化时生效。

## 构建与停止

在 frontend 执行 npm run build，在 backend 执行 mvn package。使用 Ctrl+C 停止前后端，在根目录执行 docker compose down 停止依赖并保留数据卷。
