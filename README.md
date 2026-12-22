# Housekeeper 家庭物品管理

前端按 [HTML 原型](frontend/prototype.html) 实现，使用 Vue 3、TypeScript 和 Vue Router 4。分区和物品通过 Spring Boot 接口存入 MySQL。平面图和底图保存在 MySQL，模型设置只在当前页面会话内保留，请勿录入真实 API 密钥。

Vue 应用需要启动后端。若仅预览静态样式，可打开 frontend/prototype.html。路由使用 HTML5 History 模式，部署时需要将前端页面路径回退到 index.html，并单独代理 /api。

页面在 src/views，路由在 src/router，共享组件在 src/components。src/api/client.ts 管理同源请求，src/stores/house.ts 管理库存状态，src/composables/usePlanDrag.ts 处理绘图坐标、拖动和碰撞检测。执行 npm run format 可统一格式。

## 使用本机 MySQL 启动

在 backend 目录执行 `./run-local.sh`，按提示输入 MySQL 密码。默认使用本机 3306 端口的 housekeeper 库，登录数据库的账号默认是 root，可用 DB_USER 指定专用账号。脚本只监听 127.0.0.1。数据库密码通过进程环境传入。

另开终端在 frontend 目录执行 `npm ci` 和 `npm run dev`。打开 Vite 提示的地址，直接进入库存页面。

开发阶段已暂停应用登录和鉴权，能访问接口的客户端都能修改或删除库存。后端默认只监听 127.0.0.1，请勿对外暴露后端或 Vite 代理。图片字段保存 HTTP(S) 地址，不上传文件。

## 使用 Docker 启动本地依赖（独立数据库）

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

## 库存后端

启动前等待 MySQL 就绪。Spring Boot 默认执行 [schema.sql](backend/src/main/resources/schema.sql)，创建缺少的表，不会改写已有表结构。已由外部管理表结构时可设置 `DB_INIT_MODE=never`。接口面向同一家庭的共享库存，尚未实现多用户数据隔离。

| 路径 | 方法 | 用途 |
| --- | --- | --- |
| `/api/rooms` | GET、POST | 列出或创建分区，名称唯一 |
| `/api/rooms/{id}` | GET、PUT、DELETE | 查询、替换、删除分区 |
| `/api/items` | GET、POST | 列出或创建物品，列表可加 `?roomId=1` |
| `/api/items/{id}` | GET、PUT、DELETE | 查询、替换、删除物品 |
| `/api/items/{id}/room` | GET、DELETE | 查询或解除分区关联 |
| `/api/items/{id}/room/{roomId}` | PUT | 建立或更换分区关联，无需请求体 |

请求使用 JSON。分区与物品共用必填字段 `name`，可选 `description`、`imageUrl`。物品还可传正整数 `quantity`（默认 1）、`expiresOn`、`roomId`。PUT 为全量替换，省略分区或到期日会清空对应字段。单件物品最多关联一个分区。删除分区只清除关联，保留物品。

创建物品的请求示例（省略 roomId 即可先不分区）

```json
{"name":"鲜牛奶","quantity":2,"description":"冷藏","expiresOn":"2027-01-05","roomId":1}
```

物品列表和详情返回 `remainingDays`，按上海日历日计算。正数为剩余天数，0 表示今天到期，负数表示已过期，null 表示未设置。创建返回 201，删除返回 204，参数错误返回 400，资源不存在返回 404，名称冲突返回 409。

本地接口无需认证、Cookie 或 CSRF 令牌。以下示例在同源页面的浏览器控制台执行。

```js
const response = await fetch('/api/items', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ name: '鲜牛奶', quantity: 2 })
})
console.log(response.status, await response.json())
```

在 backend 目录运行 `mvn test` 可使用 H2 的 MySQL 兼容模式和随机 HTTP 端口执行集成测试，无需连接业务库。

## 房屋平面图

1. 先在「房屋分区」建立房间，再进入「房屋平面图」新建图纸。第一张自动成为首页默认图。创建时会先保存空图，取消编辑仅放弃本次布局修改。
2. 选择房间工具，核对「绑定分区」再拖出矩形。也可选择多边形，逐点点击后闭合。允许先画未绑定图形，之后用选择工具绑定。只有绑定过的房间可以打开物品抽屉。
3. 选中图形可拖动、用蓝色手柄缩放、按 90° 调整外框方向或选择颜色。走廊和房间不能重叠，多边形的重叠在保存时检查。门、窗、墙体、家具、文字可覆盖在房间上。支持 50 步撤销与重做。
4. 可选用本地 JPG、PNG 或 WebP 作描图底图。文件上限 12 MiB，浏览器将其缩放为最长边不超过 1600 像素的 JPEG，编码后上限 150 万字符。底图与图形一起保存，不自动识别户型。
5. 点击「保存布局」后，在查看模式点击房间，即可搜索、新增、编辑、删除物品。电脑显示右侧抽屉，手机显示底部抽屉。首页显示默认图，非默认图通过 /plan?plan=编号 定位。

当前按免登录开发模式共享图纸。删除图纸仅级联删除图形。删除分区后图形保留并解除绑定，相关物品变为未分区。

| 接口 | 用途 |
| --- | --- |
| GET /api/floor-plans | 图纸列表，不含底图内容 |
| POST /api/floor-plans | 创建，提交 name、可选 description 和 isDefault |
| GET /api/floor-plans/default | 默认图详情，无图时返回 204 |
| GET /api/floor-plans/{id} | 图纸与有序图形列表 |
| PUT /api/floor-plans/{id} | 提交 version、name、description 和 isDefault，传 true 可设为默认 |
| PUT /api/floor-plans/{id}/layout | 整体提交 version、canvasWidth、canvasHeight、backgroundColor、backgroundImage 和 elements |
| DELETE /api/floor-plans/{id}?version=当前版本号 | 删除图纸，若删除默认图则自动选取剩余最早创建的图纸 |

布局每次最多 500 个元素，坐标为画布整数单位，元素数组顺序决定同类图层顺序。多边形 points 使用相对包围框 0 到 1000 的整数坐标，例如 `0,0 1000,0 0,1000`。保存失败会回滚整个事务。版本不匹配返回 409，需重新加载后再编辑。
