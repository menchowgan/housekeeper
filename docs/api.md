# Inventory and floor plan API

[Housekeeper](../README.md) · [User guide](guide.en.md)

## Session permissions

New accounts are always USER. SessionGuard reads the current role for each authenticated request. Missing authentication returns 401. A role denial returns 403 with `X-Access-Denied: role`. The response header `X-Account-Role` lets the client refresh navigation. Client-supplied roles are never trusted.

| Minimum role | Session API |
| --- | --- |
| USER | Own account and profile, items, rooms, floor plans, inventory import/export |
| MEMBER | All of the above, plus `/api/assistant/**`, `/api/reminders/**`, `/api/plugins/**` for the current account |
| ADMIN | All of the above, plus `/api/admin/users/**` and `/api/admin/performance` |

Roles grant features. Family roles govern shared records. Personal settings stay private. The separate provisioning API at `/api/users` still requires its configured administrator Bearer token. Keep it off the client. The built-in admin recovery rules remain unchanged.

Registration, password change, recovery and provisioning require a new password of 8 to 128 characters that includes an uppercase letter, a lowercase letter, a digit and a special character. Login still accepts existing passwords that predate this rule. Weak new passwords return 400.

Usernames are unique without regard to case. `GET /api/auth/username?username=` reports whether a trimmed name is free; `admin` is reserved. Login, recovery and household search match names case-insensitively. A duplicate registration or rename returns 409.

## Single household sharing

Open Settings → Family sharing. Each account has one active membership. The first startup backfills families and memberships in two set operations. The original inventory owner key is the stable home key. Joining changes only the active membership. Personal inventory and layouts remain stored and become accessible again on departure. Items created while sharing belong to that home. There is no switcher or automatic merge.

All routes below require a session. GET returns JSON and successful mutations return 204.

| Route under `/api/family` | Request | Result |
|---|---|---|
| root | GET | Name, caller role, members, incoming invitations and authorized outgoing invitations |
| root | PUT `{"name":"Home"}` | Owner renames the home, 1–48 characters |
| `/search?username=alex` | GET | Managers and owners can look up an active account by username, ignoring case |
| `/invitations` | POST `{"username":"alex","role":"MEMBER"}` | Invite a different user for seven days |
| `/invitations/{id}/accept` | POST | Recipient joins if their home has no other members. Other invitations to or from that personal home expire |
| `/invitations/{id}/reject` | POST | Recipient declines |
| `/invitations/{id}/cancel` | POST | An authorized manager or owner revokes the invitation |
| `/members/{userId}` | PUT `{"role":"GUEST"}` | Update a subordinate member |
| `/members/{userId}` | DELETE | Remove a subordinate member or leave as a non-owner |

- GUEST can read rooms, items and layouts. MEMBER can also modify items. MANAGER can manage rooms, plans, imports, exports, members and guests. OWNER can also rename the family and appoint or remove managers. No role grants AI access by itself.
- Authenticated home responses include `X-Family-Role` and `X-Family-Id`. Echo the ID on requests to detect stale pages. The server resolves membership independently. GET `/api/auth/me` includes `X-Family-Invitations` for the account badge.
- Personal chat history, memory, reminders, credentials and plugin settings stay with the actor. AI inventory lookups and spatial tools use the active home. Confirmations use the same protected item endpoints as manual actions. Previous conversations are retained even after leaving.
- Invalid input returns 400, insufficient permission 403, unavailable resources 404 and duplicate invitations or membership conflicts 409. Refresh the household before retrying. Expiration uses Unix milliseconds. Lists are unpaged and ordered by owner then user ID for members, latest expiry then invitation ID for invites.
- The overview uses at most five service queries regardless of member count, plus authentication and membership lookup. Member changes lock the affected membership rows in user ID order. MySQL uses `idx_family_members` for household membership and `idx_family_inbox` for pending invitations.
- Back up before upgrading. If SQL initialization is disabled, apply the new tables from schema.sql first. Before rolling back to a personal-only release, end sharing and retain the family tables for recovery. Never reassign shared inventory to departing users.

### Invitation cleanup

The invitation expires after seven days. Read and accept operations check the MySQL timestamp immediately. After commit, Redis stores only the invitation UUID and its expiry score in `housekeeper:family:invites:expiry:v1`. The worker checks up to 256 due IDs every second. A bounded SQL delete verifies both UUID and deadline before queue acknowledgement. Previously cancelled, rejected or accepted IDs are harmless and leave the queue at their original deadline.

An independent indexed sweep runs at startup and every minute for up to 256 expired rows per pass. This covers pre-upgrade data, missed scheduling and Redis outages. Backlogs may take multiple passes. Setting `HK_INVITE_REDIS=false` leaves the database sweep enabled.

## Personal profile

Every signed-in role can read and replace its own profile with `GET /api/profile` and `PUT /api/profile`. The authenticated session selects the owner. Login name and role are managed separately. Interests stay private. Members and exact username matches can see the nickname and avatar. A prompt that explicitly includes `{{user.nickname}}` uses the nickname or falls back to the login username. Avatar and interests are excluded.

```json
{"nickname":"Alex","avatar":null,"interests":["Coffee","Hiking"],"version":0}
```

The initial GET returns an empty nickname, a null avatar, an empty array and version 0. PUT accepts a nickname of up to 32 characters and up to 12 nonblank interests of up to 24 characters each. An empty nickname falls back to the username. Tags are trimmed and deduplicated case-insensitively.

- PUT multipart/form-data with a JSON part named `profile` and a binary `avatar` part containing a square JPEG up to 256 × 256 pixels and 135000 bytes. The editor converts JPG, PNG and WebP locally.
- PUT JSON with the current avatar URL to retain it or null to remove it. Legacy JPEG data URLs are converted on write. MySQL stores only a relative key such as `avatars/<uuid>.jpg`.
- GET `/api/files/avatars/{file}` requires a signed-in session with access to the profile, through ownership, shared membership or the latest successful avatar search in that session. Unauthenticated requests receive 401. Other requests and missing files return 404. The Nginx file service uses an internal redirect after authorization. Native development uses an authenticated file response.

Supply the last version on every PUT. Success returns the normalized profile with its version incremented. Invalid data returns 400 and concurrent edits return 409. Reload the profile before reconciling a conflict. A profile is stored in `user_profiles` on first save and deleted with the account.

## Inventory Backend

Wait for MySQL to be ready before starting. Spring Boot runs [schema.sql](../backend/src/main/resources/schema.sql) by default, creating missing tables. On upgrade, the backend also adds ownership columns and account-specific indexes to legacy MySQL tables. Unassigned records stay hidden until ownership is explicitly set.

| Path | Method | Purpose |
| --- | --- | --- |
| `/api/rooms` | GET, POST | List or create rooms; names are unique per household |
| `/api/rooms/{id}` | GET, PUT, DELETE | Get, replace, or delete a room |
| `/api/items` | GET, POST | List or create items; the list supports `?roomId=1` |
| `/api/items/overview` | GET | Active household record count, unit totals, room and furniture counts, four newest records and up to five due records |
| `/api/items/page` | GET | Filtered records, total quantity, effective page and rows |
| `/api/items/{id}` | GET, PUT, DELETE | Get, replace, or delete an item |
| `/api/items/{id}/room` | GET, DELETE | Get or remove the room association |
| `/api/items/{id}/room/{roomId}` | PUT | Create or change the room association; no request body needed |

Inventory and expiry lists use `GET /api/items/page?page=1&size=15` with a choice of 5, 15 or 20 rows. Changing the size returns to page 1. Floor plan drawers use 30 rows. Page numbers start at 1 and are clamped to the final page. The default size is 30 and maximum is 100. Filter by `roomId`, `unassigned=true`, `furnitureId`, `excludeFurniture` or a literal case-insensitive name or furniture substring `q`. Use `status=all|late|soon|due` for all records, overdue, today through seven days ahead, or both overdue and soon. Days use Asia/Shanghai. Ordering is descending ID, optionally prefixed with ascending expiration date via `expiry=true`. The legacy unpaged GET remains available to older clients. Page selection applies only to visible records.

Requests use JSON. Rooms and items share the required field `name`, with optional `description` and `imageUrl`. Items also accept a positive integer `quantity` (default 1), `expiresOn`, and `roomId`. PUT performs a full replacement; omitting the room or expiration date clears the corresponding field. An item can belong to at most one room. Deleting a room removes only the association and keeps the items.

### Concurrent inventory updates

Item responses include a positive `version`. PUT /api/items/{id} requires that version in the JSON body. Missing or stale versions return 409. Reload before editing again. Single DELETE accepts a version query parameter. POST /api/items/{id}/adjust accepts a version with its previous-state fields. A confirmed zero deletes the row.

POST /api/items/{id}/delta accepts a signed change such as `{"delta":-3}` and requires a UUID `Idempotency-Key` header. Success returns 204. Zero changes and results outside 1 through 2147483647 return 409. Use adjust for confirmed removal.

POST /api/items, /api/items/batch and /api/items/{id}/adjust also accept this header. Requests without a key do not get deduplication. Reuse the same UUID and payload for retries of one intent. Within a household and actor, replays return the recorded result. A different action or payload under that key returns 409. Records are eligible for hourly cleanup after seven days. Do not retry old actions after that window. The application creates inventory_operations through schema.sql and upgrades existing items to version 1. Back up before migration and deploy the client and API together.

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

### Batch operations, reminders and transfers

| Method | Path | Request |
| --- | --- | --- |
| POST | `/api/items/batch` | Object with an `items` array of up to 30 additions |
| POST | `/api/items/batch-delete` or `/api/rooms/batch-delete` | `{"ids":[12,18]}` with up to 10,000 distinct positive IDs. A missing or inaccessible ID rolls back the batch |
| POST | `/api/items/{id}/adjust` | [StockAdjustment](../backend/src/main/java/com/housekeeper/dto/StockAdjustment.java). A stale snapshot returns 409. Zero removes the record |
| GET, POST | `/api/reminders` | List reminders or create one with `{"content":"Buy milk","remindAt":"2030-01-09T09:00"}`. The time is optional and uses Beijing time |
| DELETE | `/api/reminders/{id}` | Complete and remove one reminder |
| GET | `/api/inventory/export?scope=all` | Accepts `all`, `rooms` or `items` |
| GET | `/api/floor-plans/export` | Add `?id=1` for a single plan |
| POST | `/api/inventory/import` or `/api/floor-plans/import` | Send the corresponding JSON document. See [migration order](backup.md) |

## Floor Plans

1. First create rooms in "Rooms", then open "Floor plan" to create a new plan. The first plan automatically becomes the default plan on the home page. Creation saves an empty plan first; canceling editing discards only the current layout changes.
2. Select the room tool, check "Link room", and drag out a rectangle. You can also choose the polygon tool and click point by point to close the shape. Unbound shapes can be drawn first and linked later with the select tool. Linked rooms and named furniture can open the item drawer.
3. Selected shapes can be dragged, resized with blue handles, rotated in 90° increments, or recolored. Corridors and rooms cannot overlap; polygon overlaps are checked when saving. Doors, windows, walls, furniture, and text can be layered over rooms. Supports up to 50 steps of undo and redo.
4. Optionally use a local JPG, PNG, or WebP file as a tracing background. Files are limited to 12 MiB; the browser scales the image to a JPEG with a longest side of at most 1600 pixels, with an encoded limit of 1.5 million characters. The background is saved with the shapes and floor plans are not automatically recognized.
5. After clicking "Save layout", click a room in view mode to search, add, edit, and delete items. On desktop the drawer appears on the right; on mobile it appears at the bottom. The home page shows the default plan; non-default plans are opened via `/plan?plan=<id>`.

Each household has its own floor plans and default plan. Deleting a plan removes its shapes and furniture links but retains the items. After deleting a room, shapes remain and are unlinked, and the related items become unassigned.

| API | Purpose |
| --- | --- |
| GET /api/floor-plans | List plans, without background image content |
| POST /api/floor-plans | Create with name, optional description, and isDefault |
| GET /api/floor-plans/furniture | Named furniture and containing rooms |
| GET /api/floor-plans/default | Default plan details; returns 204 when none exists |
| GET /api/floor-plans/{id} | Plan and its ordered shapes |
| PUT /api/floor-plans/{id} | Submit version, name, description, and isDefault; pass true to set it as default |
| PUT /api/floor-plans/{id}/layout | Submit version, canvasWidth, canvasHeight, backgroundColor, backgroundImage, and elements as a whole |
| DELETE /api/floor-plans/{id}?version={version} | Delete a plan; if the default plan is deleted, automatically select the earliest remaining plan |

A layout can contain at most 500 elements; coordinates are integer canvas units, and the order of the elements array determines layer order within the same category. Polygon points use integer coordinates from 0 to 1000 relative to the bounding box, for example `0,0 1000,0 0,1000`. A failed save rolls back the entire transaction. A version mismatch returns 409; reload before editing again.

## Saving assistant sessions

`GET /api/assistant/sessions/{id}` returns the complete history with its revision.
`PUT /api/assistant/sessions/{id}` keeps the first `from` turns and replaces everything after them. Omit `from` to replace the full history. For a session with 100 saved turns, append one turn with the current revision as follows.

```json
{"revision":12,"from":100,"turns":[{"question":"Hello","answer":"Hi","inventory":false}],"extract":false}
```

A successful save returns HTTP 204 and advances the revision by one. A stale revision or a gap returns HTTP 409. Reload the history before reconciling conflicting edits. To clear the session send `from: 0` with an empty array. The first write converts legacy history inside the same transaction. Back up the database before upgrading. Older binaries cannot read converted sessions from the legacy column.

## Backend performance

`GET /api/admin/performance` requires an authenticated administrator. Anonymous requests return 401 and other roles return 403. The response uses `Cache-Control: no-store`. A refresh reads the latest in-memory snapshot without running diagnostic SQL or calling AI providers.

- `history` contains up to 91 samples over 15 minutes. The backend samples every 10 seconds. Each sample includes Unix time in milliseconds, process CPU and JVM heap percentages, completed requests per second and mean response milliseconds for the interval. An idle interval has a null latency. Missing CPU readings are null.
- `uptime` and `gcMs` use milliseconds. Heap sizes use bytes. `threads` counts live platform threads. The MySQL and vector connection pool fields expose active, idle, waiting and maximum counts. An uninitialized pool is null. Pool usage does not indicate database availability.
- Requests, 5xx errors and average response time are cumulative for this backend instance. The eight slowest HTTP route templates are ranked by mean duration, including streaming time. Health probes, monitor polling and unmatched paths are excluded. HTTP 200 streams with an application-level error do not count as HTTP 5xx.
- Restarting the backend clears history. No raw query strings, request bodies, account details or SQL are collected by the dashboard.

## 服务端插件配置与授权

会员和管理员可通过 `GET /api/plugins` 读取本人插件。每个插件的 `permissions` 是所需权限，`grants` 是已授权集合，`fields` 是数值配置定义，`options` 是当前值，`revision` 是当前版本。浏览器插件的权限提示和开关仅在本机生效，麦克风仍需浏览器许可。

向 `PUT /api/plugins/{id}` 发送当前 `revision`、`enabled`、`topics` 以及用户同意的 `grants` 和可选 `options`。成功返回 204，再读取最新版本。旧客户端省略 grants 或 options 保留原值，省略 revision 不检查版本。首次启用须明确提交全部所需权限。只关闭开关保留授权，撤销须同时提交 enabled=false 和 grants=[]。撤销不清除已经保存的业务数据和统计，已执行或已发出的外部请求无法追回。重复提交相同有效状态不会再次触发回调。版本过旧返回 409，需刷新后重新决定，禁止静默重试覆盖。

权限不齐时启用、越权授权、未知选项、非整数和超范围值返回 400。单次读取或工具授权复核使用一条账号限定的集合查询，配置写入在同一事务锁定账号并更新两张表。服务端使用现有用户角色、库存访问开关、插件授权及当前请求工具列表共同限制工具调用。仅内置受信插件可用，不执行上传代码。

## 空间工具集

- 会员和管理员通过 `PUT /api/plugins/space` 设置 `{"enabled":true,"topics":[],"grants":["INVENTORY_READ","PLAN_READ"]}`。默认关闭。工具按请求执行，不订阅事件。事件插件仍须至少一个主题。
- `POST /api/assistant/chat` 只有在当前账号开启插件且请求允许 inventory 时发布只读函数 `space`。query 可用 locate、contents、layout、expiring、distribution。keyword、room、furniture 使用字面子串。contents 的 id 在提供 furniture 时限定家具，否则限定分区。expiring 未指定 days 时使用 expiryDays，初始 7 天，含已过期。库存按 ID 降序，图纸按图和元素 ID 升序，汇总按数量降序、分区和家具 ID 升序。offset 从 0 开始，每页 10 条，hasMore 表示有下一页。每次空间业务查询一条 SQL，另有一次插件权限复核。
- 普通响应或流末尾的 done 增加 locations 数组，最多 30 条去重查询结果。未关联图纸时 planId 为空。分区映射多图时优先默认图，其次最小图纸 ID。结果只用于当前对话页面展示，历史会话不存储定位快照。预览按需读取现有图纸接口，不向模型发送背景图。可重复查询，不执行写入。

### 从平面图发起聊天

聊天请求可选 `scope` 参数，例如 `{"kind":"furniture","id":41}` 或 `{"kind":"room","id":9}`。仅限会员和管理员开启空间工具集并允许访问库存时使用。每一轮单独校验归属和插件状态，解析范围时复核一次授权，增加一次绑定参数的查询。位置无效、无权访问、插件或库存访问关闭均返回 412，不自动改成全屋查询。清除范围后不传 scope。已发送的提问在会话历史中带位置名称，不保存可执行的范围参数。重新打开历史会话时不自动恢复范围。范围约束库存和空间工具读取，不限制已有对话、记忆和用户自定义提示词。库存变更仍需确认。

### Household audit plugin

Both routes require a session and use the active household. Send the current `X-Family-Id` header to reject a stale household view.

- `PUT /api/family/audit` accepts `{"enabled":true}` or `{"enabled":false}`. Only the household owner may change this setting. Success returns 204.
- `GET /api/family/audit` returns `enabled`, `canConfigure`, `entries` and the optional cursor `next`. Owners and household managers can read it even when logging is off. Other household roles receive 403. Optional query parameters are `topic` (STOCK or ROOMS), `actor` (full username) and `before` (exclusive entry ID from the preceding page's next cursor). Results are newest ID first, up to 20 per page.
- Each entry has an ID, actorId, username, time in epoch milliseconds, kind and previous/current snapshots. Creation has only current state and removal has only previous state. Snapshots include object ID and name, plus inventory quantity, expiry date and assigned room and furniture when applicable.

### Account vision settings

Members and administrators use `GET /api/assistant/settings/vision` for the effective route, host, ready flag, saved independent key presence, allowed bases and revision. The default is FOLLOW at revision 0. No raw key is returned. `PUT` to the same path requires mode, destination, model and revision. A stale revision returns 409. A successful save increments the revision. Re-read before retrying a lost response.

| Mode | Destination | Model |
| --- | --- | --- |
| FOLLOW | Empty string | Empty string, resolves to active chat |
| PROFILE | Existing provider ID | Catalog model, uses that provider’s saved key |
| OPENAI | Approved base URL | Vision model accepting Chat Completions |
| OLLAMA | Approved base URL | Local vision model accepting /api/chat |

For explicit endpoints, optional `key` is accepted over HTTPS only. Blank preserves the encrypted key for the same endpoint and protocol. Set `clearKey` to true to remove it. Switching away from an explicit endpoint discards its independent key. The API never copies credentials between endpoints.

`POST /api/assistant/settings/vision/models` accepts the same unsaved input for OPENAI and OLLAMA with an empty model string. The backend requests `/models` or `/api/tags` from the approved address using the matching independent key. Returns up to 500 unique names. No images or inventory are sent. No configuration is changed. Listing a model does not establish image support.

`POST /api/assistant/settings/vision/test` accepts the same input without saving it. The test sends one generated color chart, compares three color names and returns elapsed `ms`. This shares the scan concurrency limit, may incur charges, and does not measure receipt accuracy. A failed test does not switch providers.

### Photo and receipt intake

Members and administrators with write access to the active household can call `POST /api/assistant/scan`. The JSON fields are `provider`, `model` and `revision` from `GET /api/assistant/settings/vision` (legacy clients may omit revision only before the first save), `mode` (RECEIPT or OBJECTS), `language` (zh-CN, en or fr) and `image` (JPEG Base64, no URI prefix, up to 2,800,000 characters, either edge at most 2048 pixels). The selected vision endpoint must accept OpenAI image_url data URLs or native Ollama messages with images. The server re-encodes the photo and sends it to that provider only. It does not persist the photo or send chat history, household locations or inventory.

The response is an ordered array of at most 30 proposed items (name, positive integer quantity and optional expiresOn). No stock changes occur. Empty means no match. Retries can incur provider charges. Invalid image or input returns 400, changed model 409, reported overflow 413, missing key 422, busy or rate limited 429, upstream failure or malformed output 502. The endpoint performs no inventory SQL and makes one model call per scan, with two concurrent scans per instance.

After review send the edited rows to `POST /api/items/batch` with roomId and/or furnitureId. Furniture within a room requires its matching roomId. Furniture outside any room can be used alone. An inaccessible location or a conflicting room rolls back the entire batch. Do not automatically repeat a write on a lost response. Check inventory first.

### Temporary phone photo relay

Use the same reachable site and signed-in account on both devices. The QR code points to `/items#photo=<ticket>` and is generated in the browser. Camera previews require HTTPS or localhost on desktop. Loopback addresses cannot be used to pair a phone.

All routes below are POST under `/api/assistant/photo/`. The same AI membership and household write permissions as scanning are required. Each active account has at most one pending transfer, scoped to its current household. A new transfer replaces the previous one. Tickets expire after 180 seconds. Each application instance keeps up to eight transfers in memory, clears expired slots every 15 seconds, and loses them on restart. Both devices must reach the same instance.

- `start` returns a JSON object with a random UUID in `ticket`. Capacity exhaustion returns 429.
- `upload` takes `ticket` and `image` (JPEG Base64 without URI prefix, up to 2,800,000 characters), once. Returns 204.
- `receive` takes `ticket`. Poll every two seconds. Returns an empty object while waiting, then an object with `image` and consumes the transfer. If that response is lost, start a new transfer.
- `cancel` takes `ticket` and removes the transfer, returning 204. Unknown, expired, consumed, mismatched or reused tickets return 410.

The relay never submits an image to a model or writes inventory. The receiving user explicitly starts recognition and confirms inventory separately.

### Room floor finishes

Layout reads, saves and JSON transfers support optional `floorMaterial` on `ROOM` elements only. Values are `TILE`, `OAK`, `WALNUT`, `PARQUET` and `TERRAZZO`. Missing or null uses the original solid `fillColor`. Other values return 400.

### Floor plan read cache

GET /api/floor-plans/default and GET /api/floor-plans/{id} share a Redis entry per household, plan, version and default flag. Each read checks the current household and plan in SQL first. Saving a layout, editing metadata or deleting a bound room changes the version. An editor holding an older version must reload after a conflict. Deleted plans are immediately unreachable. Superseded keys expire after 15 minutes. Responses above 512 KiB skip caching. Redis outages bypass caching for 30 seconds. Set HK_PLAN_CACHE=false in the backend environment to disable. Use a separate Redis database per deployment and clear the plan cache before restoring an older database snapshot.

### Live household inventory

Open `GET /api/items/events` with a signed-in session and Accept `text/event-stream`. The server resolves household membership from the session. No household ID is accepted. Events carry no personal or inventory data.

- `locations` starts every subscription. Reload rooms, furniture, inventory and visible layouts. It also signals changes to rooms and floor plans.
- `stock` invalidates the overview and active inventory queries.
- `heartbeat` keeps idle connections open approximately every 15 seconds.
- `reset` closes an invalid subscription. Clear household state and reauthenticate before reconnecting.

Streams rotate after 15 minutes. Reconnect by opening a new stream and loading a fresh snapshot. Intermediate notifications can merge. Inventory and location revision counters on families advance in the mutation transaction. Every 1.2 seconds each node checks committed revisions, membership and password versions in batches of up to 256 active connections. No subscribers means no polling. Proxies should respect X-Accel-Buffering: no and allow idle intervals longer than the heartbeat. Web clients close hidden tabs' streams and reconnect on visibility.
