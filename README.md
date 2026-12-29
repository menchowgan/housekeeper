# Housekeeper — Home Inventory Management

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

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

- Each environment includes the frontend, Spring Boot, MySQL 8.4, PostgreSQL 17 with pgvector, and Redis 7, with its own network and persistent volumes. All three can run concurrently and do not import data from the host's port 3306 or the original Compose setup. First startup creates an empty database; the backend runs schema.sql to create tables automatically.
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
2. Select the room tool, check "Link room", and drag out a rectangle. You can also choose the polygon tool and click point by point to close the shape. Unbound shapes can be drawn first and linked later with the select tool. Linked rooms and named furniture can open the item drawer.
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

## Move inventory between environments

In Overview, Items or Rooms, choose **Import / export → All rooms and items → Export JSON**. In the new environment sign into the intended account, open the same dialog, choose the JSON file, check the counts, and click **Import now**. The other export scopes are rooms only, or all items plus referenced rooms. Search filters are ignored. Files are UTF-8 JSON, with a 5 MiB import limit.

The version 1 format uses `format: "housekeeper.inventory"`, numeric `version: 1`, and arrays `rooms` and `items`. Rooms are linked by name. Items keep names, descriptions, image URLs, quantities, ISO expiry dates and locations. No account IDs, credentials or database IDs are transferred. Floor plans and image binaries are excluded. An item is linked to furniture only when its plan name, furniture name and room constraints identify one destination match. Otherwise it keeps its room and the report counts the missing link.

Import is an additive transaction, not a sync. Existing rooms with identical names are reused without overwriting their metadata. Identical item records are matched by all stored fields and resolved location, respecting multiple copies within the file. Changed quantities or expiry dates create separate records. Replaying a file against unchanged inventory adds nothing. Invalid files make no changes. Import only files you trust since item images can reference external hosts.

## Assistant prompts

Open **Settings → Prompts** to edit conversation, inventory, summary and memory-extraction instructions for the current account and provider. Save all changes to apply them to subsequent calls. Reset individual prompts and save to follow future application defaults. Inventory instructions apply only with inventory access. Permission checks, confirmation, summary length and extraction format remain application-managed. Instructions go to the assigned model and use context space. Keep them concise and do not include secrets. Existing summaries and memories are not regenerated.

### Presets and dynamic entries

The first visit seeds a household preset from your four existing instructions. Save the library to persist all drafts for this account and provider. Create or duplicate presets, drag groups and entries, or use arrow buttons. From the composer, pin one preset per session or follow the current default. Removing a preset returns its sessions to the default. Old single-prompt clients cannot overwrite a saved library.

Entries run in display order within the relevant task. Stock entries require inventory access. Intent triggers use keyword heuristics, including a separate batch-stocking rule. Custom keywords are comma-separated alternatives, case insensitive. Disabling a prompt entry does not disable the corresponding service. Use assistant permissions to disable access. There are up to 24 presets, 20 groups per preset, 40 entries per group and 80 entries total per preset.

Insert variables such as {{date}}, {{user.name}}, {{assistant.name}} (preset name) and {{room.list}}. Dates use Asia/Shanghai. Inventory counts measure records, expiry includes today through day seven, and room names are limited to 50. Inventory variables are excluded from summary and extraction. Unavailable variables skip the containing entry. Preview estimates an empty chat without any model call or retrieval. It uses a placeholder session ID and lists background instructions separately. Check the chat debug panel for actual history, memories and tool calls.

### Move prompts between environments

In Settings → Prompts, export the current preset, all presets, or expand a group to export just that group. Exports include the current draft. JSON files contain literal prompt text, variables, order, triggers and enabled flags. Check the text for sensitive information before sharing. Credentials, account IDs, provider settings and chat bindings are not exported.

On another installation, use Import JSON to add presets as new copies or append a group file to the selected preset. Append groups also accepts a single-preset file. Review the draft, choose Set as default if desired, then Save all changes. Import leaves existing presets and the local default intact. All groups start collapsed. Try the [sample group](examples/prompts/xiaoshi.json).

Files are UTF-8 JSON with format `housekeeper.prompts` and version `1`. Group files contain a `groups` array. Preset files contain a `presets` array of objects with `name` and `groups`, plus a zero-based `defaultIndex` selecting the initially displayed imported preset.

## Optional chat memory

Open **Settings → AI assistant** from the navigation or composer to manage **Recall history** and **Allow inventory access**. Inventory access defaults to on and is remembered per browser and account. Enable **Recall history** to use long-term memory. The switch defaults to off and is remembered per browser, account and chat provider. Enabling it queues newly saved user messages for local extraction. Selected memory excerpts go to the chat provider when relevant. Turning it off stops new extraction requests and recall, but queued jobs can finish. Recent chat context remains separate.

Open **Manage memory** to add, search, edit, pause, resume or forget a memory. Manual memories belong to your account and provider. Mark inventory-related entries as requiring inventory access. Forgetting clears the saved fact and excludes the source turn from future extraction. The original chat remains. For pre-upgrade conversations, choose **Import past chats** to process up to 100 unprocessed turns from the latest 60 sessions per run. Messages saved while the switch was off after this upgrade are skipped. No automatic backfill occurs.

- The background worker uses Ollama `qwen3:4b` via `HK_FACT_MODEL` and `HK_FACT_URL` (native default `http://127.0.0.1:11434/api/chat`). Configure trusted endpoints only. One eligible original quote of at most 320 UTF-16 units is retained per message. Inputs longer than 1500 units, questions ending with a question mark and common credential patterns are skipped. The model may still make mistakes. Failed jobs can be retried in the panel.
- MySQL stores the queue and facts. Newer statements replace older ones when provider, account, category and normalized subject match. Backfilled messages use the session update time and turn order because individual historical timestamps were unavailable. Replaced facts do not automatically reactivate.

- Use Ollama with `qwen3-embedding:0.6b`. The backend reads `HK_EMBED_URL` (native default `http://127.0.0.1:11434/api/embed`, Docker Desktop default `http://host.docker.internal:11434/api/embed`) and `HK_EMBED_MODEL`. On NAS/Linux set the URL to a privately reachable Ollama endpoint in the deployment environment. Model changes rebuild matching vectors on demand. If unreachable, the assistant shows a notice and continues without memory.
- Retrieval considers the newest 512 active facts for this account and provider and excludes inventory-enabled turns when inventory access is off. The first 512 Unicode code points of the query are embedded. Assistant answers and raw audio are excluded.
- Each request indexes up to 24 missing vectors. Remaining history is indexed on subsequent requests. PostgreSQL stores embeddings and computes exact cosine distance with the pgvector operator `<=>` over eligible memory IDs and versions. MySQL stores the original chat text. Default cosine threshold is 0.60 and Top K is 3. Set these per account and provider under Settings → Recall & budget. Expand the current reply to inspect the excerpts. Source previews are transient. Clearing or deleting a chat keeps extracted memories by default and cancels unfinished jobs. Select the checkbox when deleting a chat to remove its linked memories and vectors too. This cannot retract text already included in other answers. Legacy session-keyed vectors are rebuilt on demand and obsolete entries are cleaned up periodically.
- The stack starts an internal `vectors` service with its own volume and per-environment credentials. Its `hk_vector` login has table-level DML permissions. The app rebuilds embeddings from active facts on demand. The former MySQL embedding cache is unused and left untouched. If PostgreSQL is unavailable, chat continues without retrieval. The backend checks for orphaned vectors one minute after startup and every 15 minutes thereafter.
- When running the backend outside the stack, provision a dedicated PostgreSQL database with pgvector for each MySQL environment. Run `deploy/init-vectors.sql` once via psql with `HK_VECTOR_PASSWORD` set, then provide the matching `HK_VECTOR_PASSWORD` and `HK_VECTOR_URL` JDBC URL to the backend. Never share a vector database between environments because cleanup uses the associated MySQL sessions as its source of truth.
- Run `sh deploy/test-vectors.sh` for isolated PostgreSQL integration tests using synthetic chats. Add `-Dtest.localOllama=true -Dtest.localFacts=true` to include real local embeddings and extraction. The script starts a disposable loopback-only PostgreSQL instance and removes it on exit. The default Maven build skips tests that require a live vector database.

### AI task models

Settings → AI model assignments stores task overrides per account and provider. The main chat model receives the first request. Once an inventory lookup returns, subsequent model calls in that turn use the inventory override. Rolling summaries use their own override. Both default to the main model. Check the model name on each call in the diagnostics panel.

New memory extraction jobs run on Ollama by default. Selecting a provider model for extraction sends eligible user messages to that provider and can generate separate charges. Legacy message import always uses Ollama. Changing this setting does not send previously queued local jobs to the provider.

To offer additional installed Ollama embedding models, set HK_EMBED_MODELS to a comma-separated list of model names in the deployment environment. All use HK_EMBED_URL. HK_EMBED_MODEL remains the default. Changes take effect after recreating the backend container. Model changes invalidate matching vector cache keys and embeddings are rebuilt on demand.

### Memory service URLs

In Settings → AI model assignments, extraction and embeddings can each use the existing configuration, a custom Ollama service, or an OpenAI-compatible base URL. Use the server-visible base, e.g. http://host.docker.internal:11434 for Ollama or https://api.openai.com/v1 for compatible requests. Do not append a task path. Pick a matching model for each task. Model discovery lists everything the endpoint reports, including models unsuitable for that task. Test with the built-in sample before saving. Tests can use paid API calls.

The server accepts exact approved bases only, with no redirects. Standard Ollama bases derived from HK_FACT_URL and HK_EMBED_URL, and https://api.openai.com/v1, are available by default. To approve other trusted services add comma-separated bases to HK_MEMORY_BASES in the stack environment and recreate the backend. Example for a trusted private Ollama server and an HTTPS proxy:

    HK_MEMORY_BASES=http://192.168.1.100:11434,https://models.example.com/v1

Anyone signed in can select approved services. Only approve servers intended for all accounts. Use HTTPS for separate API keys. Saved keys are encrypted per account, provider, task, protocol and URL. Switching protocols or bases requires entering the key again. Saving a return to existing settings removes the custom endpoint and key. Custom services receive eligible user text for extraction, or queries and memory facts for embeddings. Old message import continues to use the deployment extraction endpoint. A changed extraction route skips pending jobs tied to a different custom endpoint. Embeddings rebuild on demand.

### Retrieval and context budgets

Open /settings?tab=context to try a query with draft values. The test uses empty chat history, the current account and provider, and the inventory permission. It performs real embedding requests and may backfill vector indexes. It never submits a chat or writes a turn. Chat recall remains controlled separately. Diagnostics show up to max(8, Top K + 3) candidates with their exclusion reasons. Use Save settings to apply changes.

Default memory and summary ceilings are 15% each. Another 20% is reserved for the reply. Combined allocations cannot exceed 80%. Optional context can use only the space remaining after system instructions, the question and enabled tool definitions. History consumes remaining capacity in recent-first order. Tool follow-ups can discard additional complete old turns. Mandatory content that still exceeds the budget returns HTTP 413.

JTokkit estimates input tokens with o200k_base (or cl100k_base for older GPT models). These are proxies for providers with other vocabularies. The output reservation limits input assembly and does not force a response length. Check provider usage for actual consumption.
