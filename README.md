# Housekeeper — Home Inventory Management

The frontend follows the [HTML prototype](frontend/prototype.html) and uses Vue 3, TypeScript, and Vue Router 4. Rooms and items are persisted to MySQL through Spring Boot APIs. Floor plans and background images are stored in MySQL; each signed-in user has separate model settings in MySQL.

The Vue app requires the backend to be running. To preview static styling only, open frontend/prototype.html. Routing uses HTML5 History mode, so deployments must fall back frontend page paths to index.html and proxy /api separately.

Pages are in src/views, routes in src/router, and shared components in src/components. src/api/client.ts handles same-origin requests, src/stores/house.ts manages inventory state, and src/composables/usePlanDrag.ts handles drawing coordinates, dragging, and collision detection. Run npm run format to unify formatting.

## Run the Full Project with One Docker Command

Run any command in the table below from the project root. This requires a running Docker Engine, Compose v2.20+, BuildKit, and a POSIX shell. The first build downloads base images and Maven and npm dependencies; the host does not need Java, Node.js, MySQL, or Redis installed.

| Environment | Start or Update | Web URL | Backend Debug Port |
| --- | --- | --- | --- |
| Development | `./stack dev` | http://127.0.0.1:15173 | 18080 |
| Test | `./stack test` | http://127.0.0.1:25173 | 28080 |
| Production | `./stack prod` | http://127.0.0.1:35173 | Container network only |

- Each environment includes the frontend, Spring Boot, MySQL 8.4, and Redis 7, with its own network and persistent volumes. All three can run concurrently and do not import data from the host's port 3306 or the original Compose setup. First startup creates an empty database; the backend runs schema.sql to create tables automatically.
- The development frontend uses Vite and mounts src and index.html for hot reload. Rerun the start command after changing backend code or dependencies. Test and production frontends serve build artifacts with Nginx, supporting Vue route refreshes and /api reverse proxying. The backend build runs Maven verify, and integration tests use an isolated H2 test database.
- The script merges deploy/compose.yaml with the matching override file for the environment. On first run it generates independent database passwords in deploy/.dev.env, .test.env, or .prod.env; these files are not committed to Git. Back up the corresponding files and data volumes. If a database volume already exists, do not delete or recreate the password file; MySQL sets account credentials only during initialization.
- The application requires sign-in and scopes inventory and floor plans to the current account. Services bind only to the host loopback address by default. For UGREEN NAS deployment, run `sh stack prod` in the project directory on the NAS and access port 35173 through an SSH tunnel or an authenticated reverse proxy. Keep the development stack private. Production provides deployment configuration only; it does not automatically migrate historical data, configure domains, or issue certificates.
- If a port conflicts, append HK_WEB_PORT to the corresponding deploy/.<environment>.env file; development and test also support HK_API_PORT. The production bind address is controlled by HK_BIND. The startup script waits for health checks to pass, then prints the address.

The following operations use the development environment as an example; replace dev with test or prod to manage the corresponding environment.

```sh
./stack dev check  # Validate configuration without starting containers
./stack dev ps     # Show containers and health status
./stack dev logs   # Follow logs; press Ctrl+C to exit
./stack dev down   # Stop and remove containers in this environment, keeping data volumes
```

Running `docker compose up -d` directly in the root directory still starts only the original local dependencies. Use the stack script above for the full project.

## Start with a Local MySQL Instance

In the backend directory, run `./run-local.sh` and enter the MySQL password when prompted. By default it uses the housekeeper database on local port 3306; the database login defaults to root, and DB_USER can specify a dedicated account. The script listens only on 127.0.0.1. The database password is passed through the process environment.

In another terminal, run `npm ci` and `npm run dev` in the frontend directory. Open the address printed by Vite to go directly to the inventory page.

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

Compose is for local development only. MySQL and Redis bind to local ports 13306 and 16379 respectively. The default database account and connection settings are for local use only and must be replaced before deployment. Configure the backend through the environment variables DB_URL, DB_USER, DB_PASSWORD, REDIS_HOST, and REDIS_PORT. MySQL users and passwords take effect only when an empty data volume is first initialized.

## Build and Stop

Run npm run build in frontend and mvn package in backend. Press Ctrl+C to stop the frontend and backend; run docker compose down in the root directory to stop dependencies while keeping data volumes.

## Inventory Backend

Wait for MySQL to be ready before starting. Spring Boot runs [schema.sql](backend/src/main/resources/schema.sql) by default, creating missing tables. On upgrade, the backend also adds ownership columns and account-specific indexes to legacy MySQL tables. Unassigned records stay hidden until ownership is explicitly set.

| Path | Method | Purpose |
| --- | --- | --- |
| `/api/rooms` | GET, POST | List or create rooms; names are unique per account |
| `/api/rooms/{id}` | GET, PUT, DELETE | Get, replace, or delete a room |
| `/api/items` | GET, POST | List or create items; the list supports `?roomId=1` |
| `/api/items/{id}` | GET, PUT, DELETE | Get, replace, or delete an item |
| `/api/items/{id}/room` | GET, DELETE | Get or remove the room association |
| `/api/items/{id}/room/{roomId}` | PUT | Create or change the room association; no request body needed |

Requests use JSON. Rooms and items share the required field `name`, with optional `description` and `imageUrl`. Items also accept a positive integer `quantity` (default 1), `expiresOn`, and `roomId`. PUT performs a full replacement; omitting the room or expiration date clears the corresponding field. An item can belong to at most one room. Deleting a room removes only the association and keeps the items.

Example item creation request (omit roomId to leave the item unassigned)

```json
{"name":"Fresh milk","quantity":2,"description":"Keep refrigerated","expiresOn":"2027-01-05","roomId":1}
```

Item lists and details return `remainingDays`, calculated by Shanghai calendar days. Positive values are days remaining; 0 means it expires today; negative values mean it has expired; null means it is not set. Creation returns 201, deletion returns 204, invalid parameters return 400, a missing resource returns 404, and a name conflict returns 409.

Sign in first. Inventory APIs require the session cookie. The following example runs in the browser console on a same-origin page.

```js
const response = await fetch('/api/items', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ name: 'Fresh milk', quantity: 2 })
})
console.log(response.status, await response.json())
```

Run `mvn test` in the backend directory to execute integration tests with H2's MySQL compatibility mode and a random HTTP port, without connecting to the business database.

## Floor Plans

1. First create rooms in "Rooms", then open "Floor plan" to create a new plan. The first plan automatically becomes the default plan on the home page. Creation saves an empty plan first; canceling editing discards only the current layout changes.
2. Select the room tool, check "Link room", and drag out a rectangle. You can also choose the polygon tool and click point by point to close the shape. Unbound shapes can be drawn first and linked later with the select tool. Only linked rooms can open the item drawer.
3. Selected shapes can be dragged, resized with blue handles, rotated in 90° increments, or recolored. Corridors and rooms cannot overlap; polygon overlaps are checked when saving. Doors, windows, walls, furniture, and text can be layered over rooms. Supports up to 50 steps of undo and redo.
4. Optionally use a local JPG, PNG, or WebP file as a tracing background. Files are limited to 12 MiB; the browser scales the image to a JPEG with a longest side of at most 1600 pixels, with an encoded limit of 1.5 million characters. The background is saved with the shapes and floor plans are not automatically recognized.
5. After clicking "Save layout", click a room in view mode to search, add, edit, and delete items. On desktop the drawer appears on the right; on mobile it appears at the bottom. The home page shows the default plan; non-default plans are opened via /plan?plan=<id>.

Each account has its own floor plans and default plan. Deleting a plan cascades only to its shapes. After deleting a room, shapes remain and are unlinked, and the related items become unassigned.

| API | Purpose |
| --- | --- |
| GET /api/floor-plans | List plans, without background image content |
| POST /api/floor-plans | Create with name, optional description, and isDefault |
| GET /api/floor-plans/default | Default plan details; returns 204 when none exists |
| GET /api/floor-plans/{id} | Plan and its ordered shapes |
| PUT /api/floor-plans/{id} | Submit version, name, description, and isDefault; pass true to set it as default |
| PUT /api/floor-plans/{id}/layout | Submit version, canvasWidth, canvasHeight, backgroundColor, backgroundImage, and elements as a whole |
| DELETE /api/floor-plans/{id}?version=<current-version> | Delete a plan; if the default plan is deleted, automatically select the earliest remaining plan |

A layout can contain at most 500 elements; coordinates are integer canvas units, and the order of the elements array determines layer order within the same category. Polygon points use integer coordinates from 0 to 1000 relative to the bounding box, for example `0,0 1000,0 0,1000`. A failed save rolls back the entire transaction. A version mismatch returns 409; reload before editing again.

### 用户管理接口

启动后端或运行 `./stack` 前，设置环境变量 `USER_ADMIN_TOKEN` 为随机长令牌。所有用户管理请求都需携带 `Authorization: Bearer <令牌>`。未配置或校验失败时返回 403。令牌仅供管理端使用，请勿写入前端代码。

- `POST /api/users` 创建用户并初始化模型配置。请求示例为 `{"username":"amy","password":"example-password"}`。
- `GET /api/users` 获取列表，`GET /api/users/{id}` 获取详情。
- `PUT /api/users/{id}` 更新用户，需传 username，省略 password、role 或 status 时保留原值。
- `DELETE /api/users/{id}` 同时删除用户及其配置。

用户名最多 64 个字符且唯一，密码为 8 至 128 个字符。status 可选 ACTIVE（默认）或 DISABLED，role 可选 USER（默认）、MEMBER 或 ADMIN。禁用账号无法登录或继续调用助手接口。管理接口仍使用独立令牌。接口不返回密码哈希和 API Key。

## 账号和 AI 助手

运行 `./stack dev` 后打开 [注册页](http://127.0.0.1:15173/register)。注册成功即登录，进入 [模型设置](http://127.0.0.1:15173/settings) 保存个人 API Key，再打开 [AI 助手](http://127.0.0.1:15173/assistant)。从受保护页面进入登录时会返回原页面。会话保存在后端内存中，重启后需重新登录。

- 在设置页或对话工具栏选择服务商，再选择模型，填写该服务商的 API Key 并保存。支持 [DeepSeek](https://api-docs.deepseek.com/)、[千问（阿里云百炼北京）](https://help.aliyun.com/zh/model-studio/compatibility-of-openai-with-dashscope)、[OpenAI GPT](https://developers.openai.com/api/docs/models/gpt-5-mini) 与 [Google Gemini](https://ai.google.dev/gemini-api/docs/openai)。千问密钥需匹配北京地域。预设模型由服务端 ModelCatalog 提供，实际可用性取决于服务商和密钥权限。
- 新用户默认选择 OpenAI 的 `gpt-5-mini`。部署者可通过 `AI_ENDPOINT` 和 `AI_MODEL` 提供自定义兼容服务。普通用户只能选择后端列出的模型和服务商，不能指定请求地址。自定义服务请使用可信的 HTTPS 地址。
- 每个用户在 `user_ai_profiles` 中按服务商保存加密密钥和最近选择的模型。切换服务商将清空当前对话并关闭附带库存。上下文和历史轮数按账号共用。GPT-5 系列和 Gemini 使用默认温度。旧版密钥仅用于原部署的默认服务，重新保存该服务的设置后迁移到新表。
- 配置接口返回 `providers` 和当前 `provider`、`model`。保存配置时一并提交这两个字段，对话请求也带上所选服务商和模型，避免其他标签页切换模型后误发对话。密钥状态只表示已保存，不代表认证成功。
- `./stack` 自动在每个环境的密码文件中生成 `HK_CONFIG_KEY`。请和数据卷一起安全备份，丢失后原密钥无法解密。个人密钥以 AES-GCM 密文保存在 MySQL，接口仅返回是否已配置。留空保存会保留密钥，勾选移除可删除密钥。
- 发送问题会将问题和近期对话发给所选服务，可能产生费用。勾选“附带库存”会额外发送当前用户物品的名称、数量、分区、到期日期和剩余天数。取消勾选后如需排除先前回答中的库存信息，请清空对话。
- 对话只保留在当前页面。压缩轮数采用滚动窗口，最多携带最近 50 轮，超出时丢弃较早对话。输入预算按 UTF-8 字节保守估算，未使用特定模型的分词器。
- 会话接口为 `POST /api/auth/register`、`POST /api/auth/login`、`GET /api/auth/me`、`POST /api/auth/logout`。配置使用 `GET/PUT /api/assistant/settings`，对话使用 `POST /api/assistant/chat`。登录后仅可访问自己的助手配置、物品、分区和平面图。

## 用户隔离与角色

开发环境首次启动时，若尚无同名账号，会按要求创建 `admin`，初始密码为 `admin`。这个弱密码仅用于本机 Docker 开发栈，测试和生产环境不默认创建该账号。已有账号不会在重启时被重置。

- 访问 [用户管理](http://127.0.0.1:15173/admin/users) 需要管理员会话。管理员可查看用户名、创建时间、状态及角色，不能读取他人的家庭数据、密码或 API Key。
- `GET /api/admin/users` 列出账号，`PUT /api/admin/users/{id}/role` 接收 `{"role":"MEMBER"}` 等请求。不能修改自己的角色或内置管理员角色。管理页面不需要旧版 CRUD 接口的令牌。
- 普通用户 USER、会员用户 MEMBER 和管理员 ADMIN 分别通过 roles 和 user_roles 表记录。每个账号有一个角色。会员目前与普通用户具有相同的家庭功能。角色更新后服务端下次请求即生效，页面重新获得焦点或刷新后同步导航。

## 修改密码与角色确认

登录后点击顶栏的“修改密码”（窄屏为锁形图标），输入当前密码并两次输入新密码。新密码长度为 8 至 128 个字符，不能与当前密码相同。保存后需要在所有设备上重新登录。开发环境已修改的 admin 密码不会在容器重启后恢复为初始密码。

`PUT /api/auth/password` 只修改当前登录账号，提交 `currentPassword` 和 `newPassword`。成功返回 204。旧会话再次请求受保护接口时返回 401。

管理员在用户管理页选择新角色后，弹窗会显示账号、原角色及目标角色。选择“确认修改角色”才会提交，取消或关闭弹窗保留原角色。
