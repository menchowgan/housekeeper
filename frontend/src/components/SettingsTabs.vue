<script setup lang="ts">
import PromptSettings from './PromptSettings.vue'
import { settings } from '../stores/session'
import { useId } from 'vue'
import ContextSettings from './ContextSettings.vue'
import TaskModelSettings from './TaskModelSettings.vue'
import AppSwitch from './AppSwitch.vue'
import ModelSettingsForm from './ModelSettingsForm.vue'
import {
  debug,
  setDebug,
  summarize,
  setSummarize,
  inventory,
  memory,
  setInventory,
  setMemory,
} from '../stores/assistantPreferences'
import { t } from '../i18n'
import { plugins } from '../plugins'
const tabs = ['model', 'tasks', 'assistant', 'context', 'prompts', 'plugins'] as const
export type SettingsTab = (typeof tabs)[number]
const labels = {
  model: '模型设置',
  tasks: 'AI 模型任务分工',
  assistant: 'AI 助手设置',
  context: '检索与预算',
  prompts: '提示词管理',
  plugins: '插件管理',
} as const
const tab = defineModel<SettingsTab>({ required: true })
defineEmits<{ saved: [] }>()
const id = useId()

function navigate(event: KeyboardEvent) {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
  event.preventDefault()
  const index = tabs.indexOf(tab.value)
  const step = event.key === 'ArrowRight' ? 1 : -1
  const next =
    event.key === 'Home'
      ? tabs[0]
      : event.key === 'End'
        ? tabs[tabs.length - 1]
        : tabs[(index + step + tabs.length) % tabs.length]
  tab.value = next
  document.getElementById(id + '-' + next)?.focus()
}
</script>
<template>
  <div class="settings-tabs" role="tablist" :aria-label="t('设置')" @keydown="navigate">
    <button
      v-for="item in tabs"
      :key="item"
      type="button"
      role="tab"
      :id="id + '-' + item"
      :data-initial="tab === item ? true : undefined"
      :aria-selected="tab === item"
      :aria-controls="id + '-panel-' + item"
      :tabindex="tab === item ? 0 : -1"
      @click="tab = item"
    >
      {{ t(labels[item]) }}
    </button>
  </div>
  <div
    v-show="tab === 'model'"
    role="tabpanel"
    :id="id + '-panel-model'"
    :aria-labelledby="id + '-model'"
  >
    <ModelSettingsForm @saved="$emit('saved')" />
  </div>
  <div
    v-show="tab === 'tasks'"
    role="tabpanel"
    :id="id + '-panel-tasks'"
    :aria-labelledby="id + '-tasks'"
  >
    <TaskModelSettings @saved="$emit('saved')" />
  </div>
  <div
    v-show="tab === 'assistant'"
    role="tabpanel"
    :id="id + '-panel-assistant'"
    :aria-labelledby="id + '-assistant'"
  >
    <div class="assistant-preference">
      <AppSwitch
        :model-value="memory"
        :label="t('记忆召回')"
        aria-describedby="memory-help"
        @update:model-value="setMemory"
      />
      <p id="memory-help" class="muted">
        {{ t('按模型分工提取长期偏好和规则，相关记忆会发送给聊天模型。') }}
      </p>
    </div>
    <div class="assistant-preference">
      <AppSwitch
        :model-value="inventory"
        :label="t('允许 AI 访问库存')"
        aria-describedby="inventory-help"
        @update:model-value="setInventory"
      />
      <p id="inventory-help" class="muted">
        {{ t('按需发送物品、位置及到期信息，变更需确认。发送新消息会取消待确认操作。') }}
      </p>
    </div>
    <div class="assistant-preference">
      <AppSwitch
        :model-value="summarize"
        :label="t('上下文总结')"
        aria-describedby="summary-help"
        @update:model-value="setSummarize"
      />
      <p id="summary-help" class="muted">
        {{
          t(
            '超过对话压缩轮数或上下文预算时，调用指定模型总结较早的消息。摘要随会话保存，会额外消耗 Token。',
          )
        }}
      </p>
    </div>
    <div class="assistant-preference">
      <AppSwitch
        :model-value="debug"
        :label="t('AI 调试面板')"
        aria-describedby="debug-help"
        @update:model-value="setDebug"
      />
      <p id="debug-help" class="muted">
        {{
          t('新回复可查看提示词、记忆和工具数据。仅在当前页面保留最近 20 轮，关闭或换会话即清除。')
        }}
      </p>
    </div>
  </div>
  <div
    v-show="tab === 'context'"
    role="tabpanel"
    :id="id + '-panel-context'"
    :aria-labelledby="id + '-context'"
  >
    <ContextSettings v-if="tab === 'context'" />
  </div>
  <div
    v-show="tab === 'prompts'"
    role="tabpanel"
    :id="id + '-panel-prompts'"
    :aria-labelledby="id + '-prompts'"
  >
    <KeepAlive :max="1">
      <PromptSettings
        v-if="tab === 'prompts' && settings"
        :key="settings.provider"
        :provider="settings.provider"
      />
    </KeepAlive>
  </div>
  <div
    v-if="tab === 'plugins'"
    role="tabpanel"
    :id="id + '-panel-plugins'"
    :aria-labelledby="id + '-plugins'"
  >
    <small class="muted">{{ t('插件偏好仅保存在此浏览器的当前账号下。') }}</small>
    <section class="assistant-preference" v-for="plugin in plugins" :key="plugin.id">
      <AppSwitch
        :label="t(plugin.name)"
        :disabled="!plugin.available"
        :model-value="plugin.enabled.value"
        @update:model-value="plugin.setEnabled"
      />
      <p class="muted">{{ t(plugin.description) }}</p>
      <p v-if="!plugin.available" role="status">{{ t('当前浏览器不支持此插件。') }}</p>
      <component v-if="plugin.enabled.value && plugin.settings" :is="plugin.settings" />
    </section>
  </div>
</template>
<style scoped>
.settings-tabs {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  background: var(--tint);
  border-radius: 14px;
  padding: 4px;
  margin: 12px 0 20px;
  gap: 4px;
}
@media (max-width: 1100px) {
  .settings-tabs {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 600px) {
  .settings-tabs {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
.settings-tabs button {
  min-width: 0;
  overflow-wrap: anywhere;
  text-wrap: balance;
  white-space: normal;
  font-weight: 600;
  padding: 10px 6px;
}
.settings-tabs [aria-selected='true'] {
  background: var(--surface);
  color: var(--blue);
  box-shadow: 0 2px 6px #14254314;
}
.assistant-preference {
  margin-top: 16px;
  padding: 12px 16px;
  background: var(--tint);
  border-radius: 14px;
}
.assistant-preference .app-switch {
  width: 100%;
  justify-content: space-between;
  flex-direction: row-reverse;
  padding: 0;
  background: transparent;
  border: 0;
}
.assistant-preference p {
  font-size: 13px;
  line-height: 1.6;
  margin-top: 4px;
}
</style>
