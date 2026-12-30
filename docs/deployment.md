# Deployment and local development

[Housekeeper](../README.md) · [User guide](guide.en.md)

## Run the Full Project with One Docker Command

Run the command for your chosen environment from the project root. This requires a running Docker Engine, Compose v2.20+, BuildKit, and a POSIX shell. The first build downloads base images and Maven and npm dependencies; the host does not need Java, Node.js, MySQL, or Redis installed.

| Environment | Start or Update | Web URL | Backend Debug Port |
| --- | --- | --- | --- |
| Development | `./stack dev` | http://127.0.0.1:15173 | 18080 |
| Test | `./stack test` | http://127.0.0.1:25173 | 28080 |
| Production | `./stack prod` | http://127.0.0.1:35173 | Container network only |

- Each environment includes the frontend, Spring Boot, MySQL 8.4, PostgreSQL 17 with pgvector, and Redis 7, with its own network and persistent volumes. All three can run concurrently and do not import data from the host's port 3306 or the original Compose setup. First startup creates an empty database; the backend runs schema.sql to create tables automatically.
- The development frontend uses Vite and mounts src and index.html for hot reload. Rerun the start command after changing backend code or dependencies. Test and production frontends serve build artifacts with Nginx, supporting Vue route refreshes and /api reverse proxying. The backend build runs Maven verify, and integration tests use an isolated H2 test database.
- The script merges deploy/compose.yaml with the matching override file for the environment. On first run it generates independent database passwords in deploy/.dev.env, .test.env, or .prod.env; these files are not committed to Git. Back up the corresponding files and data volumes. If a database volume already exists, do not delete or recreate the password file; MySQL sets account credentials only during initialization.
- The application requires sign-in and scopes inventory and floor plans to the current account. Services bind only to the host loopback address by default. For UGREEN NAS deployment, run `sh stack prod` in the project directory on the NAS and access port 35173 through an SSH tunnel or an authenticated reverse proxy. Keep the development stack private. Production provides deployment configuration only; it does not automatically migrate historical data, configure domains, or issue certificates.
- If a port conflicts, append HK_WEB_PORT to the corresponding `deploy/.<environment>.env` file; development and test also support HK_API_PORT. The production bind address is controlled by HK_BIND. The startup script waits for health checks to pass, then prints the address.

The commands below use the development environment. Substitute `test` or `prod` to manage another environment.

```sh
./stack dev check  # Validate configuration without starting containers
./stack dev ps     # Show containers and health status
./stack dev logs   # Follow logs; press Ctrl+C to exit
./stack dev down   # Stop and remove containers in this environment, keeping data volumes
```

Running `docker compose up -d` directly in the root directory still starts only the original local dependencies. Use the stack script above for the full project.

### Using a NAS

Run the production stack on the NAS. From a laptop with SSH access, forward the local port in a terminal, replacing the example username and host.

```sh
ssh -N -L 35173:127.0.0.1:35173 user@nas-host
```

While the tunnel is open, visit http://localhost:35173 on the laptop. For shared access, use a trusted HTTPS reverse proxy to the production web service. Keep the API and database ports private. The registration page creates an ordinary user. The production stack does not supply an initial admin password.

Before updating, follow the [backup checklist](backup.md). Check service status with `./stack prod ps` and inspect logs with `./stack prod logs`. If voice controls are unavailable, check the secure origin, browser speech support and microphone permission.

## Start with a Local MySQL Instance

In the backend directory, run `./run-local.sh` and enter the MySQL password when prompted. By default it uses the housekeeper database on local port 3306; the database login defaults to root, and DB_USER can specify a dedicated account. The script listens only on 127.0.0.1. The database password is passed through the process environment.

In another terminal, run `npm ci` and `npm run dev` in the frontend directory. Open the address printed by Vite to open the application.

Inventory is private to the signed-in account. The backend listens only on 127.0.0.1 by default; do not expose the backend or the Vite proxy externally. Image fields store HTTP(S) URLs; no files are uploaded.

## Start Local Dependencies with Docker (Standalone Database)

Use Node.js 24, npm, JDK 21 or later, Maven 3.9, and Docker Compose v2. Start the local dependencies and backend from the project root.

```sh
docker compose up -d
cd backend
mvn spring-boot:run
```

In another terminal, start the frontend from the root directory.

```sh
cd frontend
npm ci
npm run dev
```

Open the address printed by Vite (default http://localhost:5173). The development server proxies /api to local port 8080.

- /api/health/liveness checks whether Spring Boot is running.
- /api/health checks overall status, including MySQL and Redis. First startup must wait for MySQL initialization.

The root compose.yaml is for local dependencies only. MySQL and Redis bind to local ports 13306 and 16379 respectively. The default database account and connection settings are for local use only and must be replaced before deployment. Configure the backend through the environment variables DB_URL, DB_USER, DB_PASSWORD, REDIS_HOST, and REDIS_PORT. MySQL users and passwords take effect only when an empty data volume is first initialized.

## Build and Stop

Run npm run build in frontend and mvn package in backend. Press Ctrl+C to stop the frontend and backend; run docker compose down in the root directory to stop dependencies while keeping data volumes.

## 头像文件服务

通过 stack 启动时，独立 Nginx 服务 files 在 Docker 内网提供头像。开发、测试、生产的默认宿主机目录分别为仓库下的 `data/housekeeper-dev/uploads/avatars/`、`data/housekeeper-test/uploads/avatars/` 和 `data/housekeeper-prod/uploads/avatars/`。

在对应的 deploy 环境文件设置 `HK_UPLOADS_PATH=/volume1/docker/housekeeper/uploads` 可改为 NAS 的实际目录。每个环境使用独立目录。迁移前停止写入，复制 uploads 的内容，保留 avatars 子目录。数据库相对路径无需修改。升级前备份数据库，升级后同步备份数据库与 uploads，见[恢复说明](backup.md#avatar-files)。

首次启动 uploads-init 创建 avatars 后退出。已有目录须允许后端 UID 10001 写入和 Nginx 读取。后端挂载到 /srv/uploads，文件服务只读挂载。只对外提供前端入口，勿将头像目录公开。非 Docker 后端默认使用 ~/.housekeeper/uploads/avatars，可用 HK_UPLOAD_DIR 指定上传根目录。
