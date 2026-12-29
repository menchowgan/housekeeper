# Architecture

[Housekeeper](../README.md) · [User guide](guide.en.md)

```mermaid
flowchart LR
  UI["Vue 3 · TypeScript"] --> API["Spring Boot"]
  UI --> Voice["Browser speech API"]
  API --> MySQL["MySQL"]
  API --> Redis["Redis"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Chat / extraction / embeddings"]
```

## Request and data flow

- The browser uses same-origin API calls. The frontend container serves the application and proxies API requests to Spring Boot. The backend checks the signed-in account before accessing personal records.
- MySQL holds rooms, items, plans, reminders, chat history, memory facts and model settings. Redis is part of the stack and its health checks. PostgreSQL with pgvector supplies vector search for eligible memory facts.
- The assistant can read inventory with permission. A proposed change is shown to the user before the client calls a write endpoint. Quantity adjustments check the previous values under a database lock.
- Voice recognition and playback run through browser APIs. Ollama is an optional external model service and is not started by the stack. See [model settings](ai-configuration.md) and [memory](ai-memory.md).

## Frontend development

Paths below are relative to the repository root for links and to `frontend/` for source paths and npm scripts.

The frontend follows the [HTML prototype](../frontend/prototype.html) and uses Vue 3, TypeScript, and Vue Router 4. Rooms and items are persisted to MySQL through Spring Boot APIs. Floor plans and background images are stored in MySQL; each signed-in user has separate model settings in MySQL.

The Vue app requires the backend to be running. To preview static styling only, open frontend/prototype.html. Routing uses HTML5 History mode, so deployments must fall back frontend page paths to index.html and proxy /api separately.

Pages are in src/views, routes in src/router, and shared components in src/components. src/api/client.ts handles same-origin requests, src/stores/house.ts manages inventory state, and src/composables/usePlanDrag.ts handles drawing coordinates, dragging, and collision detection. Run npm run format to unify formatting.

## Performance

See the [regression benchmark](performance.md), [session save protocol](api.md#saving-assistant-sessions) and [plugin delivery semantics](plugins.md).
