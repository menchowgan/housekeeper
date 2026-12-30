# Inventory and floor plan API

[Housekeeper](../README.md) · [User guide](guide.en.md)

## Session permissions

New accounts are always USER. SessionGuard reads the current role for each authenticated request. Missing authentication returns 401. A role denial returns 403 with `X-Access-Denied: role`. The response header `X-Account-Role` lets the client refresh navigation. Client-supplied roles are never trusted.

| Minimum role | Session API |
| --- | --- |
| USER | Own account and profile, items, rooms, floor plans, inventory import/export |
| MEMBER | All of the above, plus `/api/assistant/**`, `/api/reminders/**`, `/api/plugins/**` for the current account |
| ADMIN | All of the above, plus `/api/admin/users/**` and `/api/admin/performance` |

Roles grant features. Household records and settings remain scoped to their owner. The separate provisioning API at `/api/users` still requires its configured administrator Bearer token. Keep it off the client. The built-in admin recovery rules remain unchanged.

## Personal profile

Every signed-in role can read and replace its own profile with `GET /api/profile` and `PUT /api/profile`. The authenticated session selects the owner. Login name and role are managed separately. Profile data is private. A prompt that explicitly includes `{{user.nickname}}` uses the nickname or falls back to the login username. Avatar and interests are excluded.

```json
{"nickname":"Alex","avatar":null,"interests":["Coffee","Hiking"],"version":0}
```

The initial GET returns an empty nickname, a null avatar, an empty array and version 0. PUT accepts a nickname of up to 32 characters and up to 12 nonblank interests of up to 24 characters each. An empty nickname falls back to the username. Tags are trimmed and deduplicated case-insensitively.

- PUT multipart/form-data with a JSON part named `profile` and a binary `avatar` part containing a square JPEG up to 256 × 256 pixels and 135000 bytes. The editor converts JPG, PNG and WebP locally.
- PUT JSON with the current avatar URL to retain it or null to remove it. Legacy JPEG data URLs are converted on write. MySQL stores only a relative key such as `avatars/<uuid>.jpg`.
- GET `/api/files/avatars/{file}` requires the owning session. Guests receive 401. Another account or a missing file returns 404. The Nginx file service uses an internal redirect after authorization. Native development uses an authenticated file response.

Supply the last version on every PUT. Success returns the normalized profile with its version incremented. Invalid data returns 400 and concurrent edits return 409. Reload the profile before reconciling a conflict. A profile is stored in `user_profiles` on first save and deleted with the account.

## Inventory Backend

Wait for MySQL to be ready before starting. Spring Boot runs [schema.sql](../backend/src/main/resources/schema.sql) by default, creating missing tables. On upgrade, the backend also adds ownership columns and account-specific indexes to legacy MySQL tables. Unassigned records stay hidden until ownership is explicitly set.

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

Each account has its own floor plans and default plan. Deleting a plan removes its shapes and furniture links but retains the items. After deleting a room, shapes remain and are unlinked, and the related items become unassigned.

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
