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

Implement [ServerPlugin](../backend/src/main/java/com/housekeeper/services/ServerPlugin.java) in the Spring component scan path and annotate the implementation with `@Component`. See [ActivityPlugin](../backend/src/main/java/com/housekeeper/services/ActivityPlugin.java) for a working example. Rebuild the backend. The [registry](../backend/src/main/java/com/housekeeper/services/PluginRegistry.java) discovers beans at startup and rejects duplicate IDs and empty topic sets.

- Choose a stable ID matching `[a-z][a-z0-9-]{0,47}`. Supply the version, display name, description, supported topics and a handler. The UI can display new server metadata without a new browser plugin. Add translations in [PluginCenter.vue](../frontend/src/components/PluginCenter.vue) and the message catalog for localized names.
- Subscribe only to relevant [event kinds](../backend/src/main/java/com/housekeeper/services/PluginEvent.java). Publishers call `PluginEvents.emit(kind, count)` with the number of affected records. The request account provides ownership. Zero counts are ignored. A batch produces a single event per affected kind. A chat proposal counts as an AI reply. Its inventory or reminder write is counted separately on confirmation.
- Handlers receive only an owner ID, event kind and count. Scope every query to that owner. This is a trusted code interface with no sandbox. Do not expose uploaded executable plugins.
- Inventory and reminder writes enqueue subscribed jobs in the business transaction. A rollback removes those jobs too. Completed chats enqueue independently. A database error at that point is logged and the reply remains available.
- Subscriptions apply when an event is published. Turning off a plugin stops new jobs and lets queued ones finish. Each instance caches up to 1,024 accounts for 10 seconds and invalidates local entries on configuration changes.
- A worker polls every 500 ms and processes at most 32 jobs per pass. Each conditional claim, handler database change and success record shares a transaction with a five-second transaction timeout. Failures retry after 0.5 and 1 second. A third failure creates a failed run. Totals and run history can lag behind writes.
- Keep handlers short. A transaction timeout does not interrupt arbitrary Java code. Set explicit network deadlines and use idempotency keys for external effects. Avoid recursive publication. Reminder events cover creation and completion only.

### API

All routes use the signed-in account. Clients cannot submit synthetic events or choose an owner.

| Method | Endpoint | Behavior |
| --- | --- | --- |
| GET | `/api/plugins` | Discover server plugins, supported topics, selected topics, status and totals |
| PUT | `/api/plugins/activity` | Replace settings, for example `{"enabled":true,"topics":["STOCK","ROOMS"]}`. At least one supported topic is required |
| GET | `/api/plugins/activity/runs` | Up to 100 recent executions in reverse order, with epoch milliseconds, event kind, affected record count and outcome |
| DELETE | `/api/plugins/activity/runs` | Clear only this account’s history for the plugin |

Replace `activity` with the registered ID. Supported categories are `STOCK`, `ROOMS`, `REMINDERS` and `ASSISTANT`.
