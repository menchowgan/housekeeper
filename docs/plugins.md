# Plugin center and development

[Housekeeper](../README.md) · [Architecture](architecture.md)

## Browser plugins

Housekeeper bundles trusted Vue and TypeScript plugins at build time. The **Settings → Plugins** panel lists the entries in the [registry](../frontend/src/plugins/index.ts). Each switch is off by default and saved by account in the current browser.

### Add a browser plugin

1. Create a module in `frontend/src/plugins/` implementing `AssistantPlugin`. Give it a stable, unique ID and add its label and description to [messages.ts](../frontend/src/i18n/messages.ts) in all three languages.
2. Import the module into [index.ts](../frontend/src/plugins/index.ts) and add its exported object to `catalog`. Supply an optional Vue settings component for configuration.
3. Use `onReply(text, index)` for a completed reply. This can also contain a proposed action or its confirmation. Treat text as untrusted and keep inventory writes behind the existing confirmation flow. Do not log private replies.
4. Implement `stop()` so repeated calls safely cancel work and release resources. Check browser capabilities in `available`. If you add a message action, supply both `action` and `onAction`.
5. Run the [frontend checks](../CONTRIBUTING.md). Verify that disabling the plugin, switching accounts or leaving the page stops its activity. Confirm that interrupted messages do not start playback.

### Built-in examples

- [Read aloud](../frontend/src/plugins/speech.ts) extracts text from Markdown, splits it into speech segments and provides replay and stop actions.
- [Continuous voice chat](../frontend/src/plugins/conversation.ts) starts only after the user selects **Start conversation**. The [assistant view](../frontend/src/views/AssistantView.vue) connects final recognition results to chat. Listening pauses during playback and resumes afterwards. Continuous mode uses the speech engine even if automatic read-aloud is off.
- For testing, enable both plugins and check that each reply is spoken once. Deny microphone access, then try ending a conversation, hiding the tab and cancelling an inventory proposal. Use a test account.

Voice features depend on the browser and may use online services. This registry runs in the frontend. It does not load third-party scripts from uploaded files or schedule jobs while the site is closed.

## Server plugins

The plugin center is available from **Settings → Plugins** and from the assistant settings dialog. Browser switches are local to the account and browser. Server switches and subscriptions are saved per account in MySQL. Both categories default to off.

### Try Household activity

1. Select **Server**, enable **Household activity** and leave Inventory selected.
2. Add a test item. Return to the plugin center, refresh and expand **Run history**. Expect one successful stocking event with a count of one regardless of the number of units in the item.
3. Turn off the inventory subscription while leaving a different category selected. Changes to items should no longer increment the inventory counter. Clearing history keeps cumulative counts.

### Register a handler

Implement [ServerPlugin](../backend/src/main/java/com/housekeeper/services/ServerPlugin.java) in the Spring component scan path and annotate the implementation with `@Component`. See [ActivityPlugin](../backend/src/main/java/com/housekeeper/services/ActivityPlugin.java) for a working example. Rebuild the backend. The [registry](../backend/src/main/java/com/housekeeper/services/PluginRegistry.java) discovers beans at startup and rejects duplicate IDs and requires topics for event handlers. Tool plugins take requests without subscribing to events.

- Choose a stable ID matching `[a-z][a-z0-9-]{0,47}`. Supply the version, display name, description, supported topics and a handler. The UI can display new server metadata without a new browser plugin. Add translations in [PluginCenter.vue](../frontend/src/components/PluginCenter.vue) and the message catalog for localized names.
- Subscribe only to relevant [event kinds](../backend/src/main/java/com/housekeeper/services/PluginEvent.java). Publishers call `PluginEvents.emit(kind, count)` with the number of affected records. The request account provides ownership. Zero counts are ignored. A batch produces a single event per affected kind. A chat proposal counts as an AI reply. Its inventory or reminder write is counted separately on confirmation.
- Handlers receive only an owner ID, event kind and count. Scope every query to that owner. This is a trusted code interface with no sandbox. Do not expose uploaded executable plugins.
- Inventory and reminder writes enqueue subscribed jobs in the business transaction. A rollback removes those jobs too. Completed chats enqueue independently. A database error at that point is logged and the reply remains available.
- Subscriptions apply when an event is published. Disabling or revoking a plugin removes queued jobs. Before delivery, the worker checks current grants, topics, role and event filters. Already running handlers can finish. Each instance caches up to 1,024 accounts for 10 seconds and invalidates local entries on configuration changes.
- A worker polls every 500 ms and processes at most 32 jobs per pass. Each conditional claim, handler database change and success record shares a transaction with a five-second transaction timeout. Failures retry after 0.5 and 1 second. A third failure creates a failed run. Totals and run history can lag behind writes.
- Keep handlers short. A transaction timeout does not interrupt arbitrary Java code. Set explicit network deadlines and use idempotency keys for external effects. Avoid recursive publication. Reminder events cover creation and completion only.

### API

All routes use the signed-in account. Clients cannot submit synthetic events or choose an owner.

| Method | Endpoint | Behavior |
| --- | --- | --- |
| GET | `/api/plugins` | Discover server plugins, supported topics, selected topics, status and totals |
| PUT | `/api/plugins/activity` | Replace settings, for example `{"enabled":true,"topics":["STOCK","ROOMS"],"grants":["EVENT_COUNTS"],"revision":0}`. At least one supported topic is required |
| GET | `/api/plugins/activity/runs` | Up to 100 recent executions in reverse order, with epoch milliseconds, event kind, affected record count and outcome |
| DELETE | `/api/plugins/activity/runs` | Clear only this account’s history for the plugin |

Replace `activity` with the registered ID. Supported categories are `STOCK`, `ROOMS`, `REMINDERS` and `ASSISTANT`.

## ToolRegistry and plugin lifecycle (2.2)

Implement `ServerPlugin.Tool` as a trusted Spring component. See [SpacePlugin](../backend/src/main/java/com/housekeeper/services/SpacePlugin.java) and [registry tests](../backend/src/test/java/com/housekeeper/services/PluginRegistryTest.java).

1. Declare a stable ID, version and permissions. For a tool, expose immutable OpenAI-compatible function schemas through `definitions()`. Names must be unique across all providers, including the built-in inventory and proposal handlers.
2. Implement `execute(name, arguments, context)`. Validate all model arguments and use the owner and scope from context. Expose read-only data. Writes require the existing proposal and explicit confirmation flow. A single provider may implement the optional location scope hook.
3. Declare bounded integer settings with `options()`. Keys use up to 48 ASCII letters or digits, starting with a letter. The settings center renders the returned ranges. Add localized labels for new option and permission keys. Space defaults to 7 expiry days and up to 10 displayed map rows per call. Household activity defaults to a minimum of one affected record per event.
4. A configuration transaction saves options and permissions, invokes `onConfigure` for changed values, grants or topics, then `onEnable` or `onDisable` for a state transition. Callbacks run per account, not per server restart. Keep effects transactional. A thrown exception rolls back database changes but cannot undo external effects. The event cache is invalidated after commit. Tool discovery and execution read the current database state independently.
5. An enabled installation predating grants retains only its original capabilities for activity and space. Newly required permissions need user approval. Settings and grants live in `plugin_preferences`, keyed by account and plugin. Apply schema.sql before startup if automatic initialization is disabled. Reapplying the schema is safe. For a rollback, disable plugins before switching binaries and preserve the preferences table. Older binaries do not enforce new permissions.

These extensions share the backend JVM. Permission declarations govern dispatch and do not sandbox trusted Java code. Browser plugin activation requires confirmation in this browser. Turning off a browser plugin stops its activity but does not reset operating system or browser site permissions.

## Household audit

Open **Settings → Family sharing → Household audit log**. The same panel is available in the server section of Plugins for users with plugin-center access. The household owner can opt in. Household managers can also review history. Account subscription and system administrator status do not grant access to another household.

Logging starts when enabled. Disabling pauses collection and retains history. Leaving the household does not remove an actor's entries. There is no automatic retention limit. Include both family_audit and family_audit_enabled in database backups.

Spring registers FamilyAuditPlugin as a FamilyPlugin. PluginEvents dispatches household callbacks inside the inventory transaction, including writes by ordinary members. Invoke added after assigning generated IDs, or obtain a completion callback before a change and run it after the write. Rollback also reverts the audit rows. Imports log created objects only. Deleting a room or changing a furniture assignment can also produce movement entries. The plugin writes one row per affected object in groups of up to 200. Descriptions, images and chat text are excluded. A change solely to excluded fields can show identical snapshots. The personal plugin queue does not receive these snapshots.

## AI meal suggestions

Enable **Settings → Plugins → AI meal suggestions** and grant inventory read access. Turn on inventory access for the assistant. In a new unscoped chat, click **Suggest a meal from my fridge** to send immediately. Chinese prompts containing “根据冰箱库存推荐菜谱” or “帮我推荐菜谱” also trigger the plugin.

The server checks the active household and any selected location, then reads up to 30 positive-quantity records from fridge or freezer rooms and furniture in one query. Names should include a recognizable term such as 冰箱, 冷藏, 冷冻, Fridge or Frigo. Expired records are skipped using the Shanghai date. Earlier expiry dates come first. Records with no date come last. Check freshness yourself.

The selected chat model receives names, quantities and expiry dates as untrusted data. The plugin asks for one meal, steps, preparation time and any missing extras. It exposes no stock mutation tools for that turn. The plugin is off by default.
