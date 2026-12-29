# Building a browser plugin

[Housekeeper](../README.md) · [Architecture](architecture.md)

Housekeeper bundles trusted Vue and TypeScript plugins at build time. The **Settings → Plugins** panel lists the entries in the [registry](../frontend/src/plugins/index.ts). Each switch is off by default and saved by account in the current browser.

## Add a plugin

1. Create a module in `frontend/src/plugins/` implementing `AssistantPlugin`. Give it a stable, unique ID and add its label and description to [messages.ts](../frontend/src/i18n/messages.ts) in all three languages.
2. Import the module into [index.ts](../frontend/src/plugins/index.ts) and add its exported object to `catalog`. Supply an optional Vue settings component for configuration.
3. Use `onReply(text, index)` for a completed reply. This can also contain a proposed action or its confirmation. Treat text as untrusted and keep inventory writes behind the existing confirmation flow. Do not log private replies.
4. Implement `stop()` so repeated calls safely cancel work and release resources. Check browser capabilities in `available`. If you add a message action, supply both `action` and `onAction`.
5. Run the [frontend checks](../CONTRIBUTING.md). Verify that disabling the plugin, switching accounts or leaving the page stops its activity. Confirm that interrupted messages do not start playback.

## Built-in examples

- [Read aloud](../frontend/src/plugins/speech.ts) extracts text from Markdown, splits it into speech segments and provides replay and stop actions.
- [Continuous voice chat](../frontend/src/plugins/conversation.ts) starts only after the user selects **Start conversation**. The [assistant view](../frontend/src/views/AssistantView.vue) connects final recognition results to chat. Listening pauses during playback and resumes afterwards. Continuous mode uses the speech engine even if automatic read-aloud is off.
- For testing, enable both plugins and check that each reply is spoken once. Deny microphone access, then try ending a conversation, hiding the tab and cancelling an inventory proposal. Use a test account.

Voice features depend on the browser and may use online services. This registry runs in the frontend. It does not load third-party scripts from uploaded files or schedule jobs while the site is closed.
