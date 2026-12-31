# AI configuration and prompts

[Housekeeper](../README.md) · [User guide](guide.en.md)

Open **Settings → Model settings**, choose a provider and model, enter credentials as required and save. Use a model that supports tool calling for inventory operations. Try asking what is in a room before testing a change. Inspect the confirmation card before approving any write.

Inventory access is enabled by default. Disable it under **Settings → AI assistant** to withhold inventory tools and reminder proposals. Remote providers can receive the question, eligible history, relevant tool output and recalled facts. For embedding configuration and retrieval tests see [Memory and retrieval](ai-memory.md).

## Photo and receipt recognition

Under **Settings → AI task models**, use the separate recognition form for both photos and shopping receipts. Choose **Use a saved provider key** to pin a vision model, for example DeepSeek Flash while chat uses Pro. Save with the recognition button. Changing chat providers later keeps the pinned route. Follow mode uses the active chat profile instead.

For a separate endpoint, choose OpenAI compatible or Ollama and select the base address. The server appends `/chat/completions` or `/api/chat` respectively. Built-in Chat Completions bases and the configured Ollama chat base are available by default. Set `HK_VISION_BASES` to a comma-separated list of additional trusted base URLs in the backend environment and recreate the backend to apply. Paths are allowed, queries and embedded credentials are rejected. The address must be reachable from the backend container. Only HTTPS endpoints can receive an independent key.

The optional test sends a generated image to the selected service. Check the displayed destination before scanning. Neither probe nor recognition writes inventory. Review the extracted rows before confirming.

## AI task models

Settings → AI model assignments stores task overrides per account and provider. The main chat model receives the first request. Once an inventory lookup returns, subsequent model calls in that turn use the inventory override. Rolling summaries use their own override. Both default to the main model. Check the model name on each call in the diagnostics panel.

New memory extraction jobs run on Ollama by default. Selecting a provider model for extraction sends eligible user messages to that provider and can generate separate charges. Legacy message import always uses Ollama. Changing this setting does not send previously queued local jobs to the provider.

To offer additional installed Ollama embedding models, set HK_EMBED_MODELS to a comma-separated list of model names in the deployment environment. All use HK_EMBED_URL. HK_EMBED_MODEL remains the default. Changes take effect after recreating the backend container. Model changes invalidate matching vector cache keys and embeddings are rebuilt on demand.

## Memory service URLs

In Settings → AI model assignments, extraction and embeddings can each use the existing configuration, a custom Ollama service, or an OpenAI-compatible base URL. Use the server-visible base, e.g. http://host.docker.internal:11434 for Ollama or https://api.openai.com/v1 for compatible requests. Do not append a task path. Pick a matching model for each task. Model discovery lists everything the endpoint reports, including models unsuitable for that task. Test with the built-in sample before saving. Tests can use paid API calls.

The server accepts exact approved bases only, with no redirects. Standard Ollama bases derived from HK_FACT_URL and HK_EMBED_URL, and https://api.openai.com/v1, are available by default. To approve other trusted services add comma-separated bases to HK_MEMORY_BASES in the stack environment and recreate the backend. Example for a trusted private Ollama server and an HTTPS proxy:

    HK_MEMORY_BASES=http://192.168.1.100:11434,https://models.example.com/v1

Anyone signed in can select approved services. Only approve servers intended for all accounts. Use HTTPS for separate API keys. Saved keys are encrypted per account, provider, task, protocol and URL. Switching protocols or bases requires entering the key again. Saving a return to existing settings removes the custom endpoint and key. Custom services receive eligible user text for extraction, or queries and memory facts for embeddings. Old message import continues to use the deployment extraction endpoint. A changed extraction route skips pending jobs tied to a different custom endpoint. Embeddings rebuild on demand.

## Assistant prompts

Open **Settings → Prompts** to edit conversation, inventory, summary and memory-extraction instructions for the current account and provider. Save all changes to apply them to subsequent calls. Reset individual prompts and save to follow future application defaults. Inventory instructions apply only with inventory access. Permission checks, confirmation, summary length and extraction format remain application-managed. Instructions go to the assigned model and use context space. Keep them concise and do not include secrets. Existing summaries and memories are not regenerated.

### Presets and dynamic entries

The first visit seeds a household preset from your four existing instructions. Save the library to persist all drafts for this account and provider. Create or duplicate presets, drag groups and entries, or use arrow buttons. From the composer, pin one preset per session or follow the current default. Removing a preset returns its sessions to the default. Old single-prompt clients cannot overwrite a saved library.

Entries run in display order within the relevant task. Stock entries require inventory access. Intent triggers use keyword heuristics, including a separate batch-stocking rule. Custom keywords are comma-separated alternatives, case insensitive. Disabling a prompt entry does not disable the corresponding service. Use assistant permissions to disable access. There are up to 24 presets, 20 groups per preset, 40 entries per group and 80 entries total per preset.

Use `{{user.nickname}}` for the nickname set in Profile. If it is blank or missing, the login username is used. `{{user.name}}` always refers to the login username. The expanded value is sent to the model when that prompt entry is included. Other variables include {{date}}, {{assistant.name}} (preset name) and {{room.list}}. Dates use Asia/Shanghai. Inventory counts measure records, expiry includes today through day seven, and room names are limited to 50. Inventory variables are excluded from summary and extraction. Unavailable variables skip the containing entry. Preview estimates an empty chat without any model call or retrieval. It uses a placeholder session ID and lists background instructions separately. Check the chat debug panel for actual history, memories and tool calls.

### Move prompts between environments

In Settings → Prompts, export the current preset, all presets, or expand a group to export just that group. Exports include the current draft. JSON files contain literal prompt text, variables, order, triggers and enabled flags. Check the text for sensitive information before sharing. Credentials, account IDs, provider settings and chat bindings are not exported.

On another installation, use Import JSON to add presets as new copies or append a group file to the selected preset. Append groups also accepts a single-preset file. Review the draft, choose Set as default if desired, then Save all changes. Import leaves existing presets and the local default intact. All groups start collapsed. Try the [sample group](../examples/prompts/xiaoshi.json).

Files are UTF-8 JSON with format `housekeeper.prompts` and version `1`. Group files contain a `groups` array. Preset files contain a `presets` array of objects with `name` and `groups`, plus a zero-based `defaultIndex` selecting the initially displayed imported preset.
