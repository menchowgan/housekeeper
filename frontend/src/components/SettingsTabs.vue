<script setup lang="ts">
import PromptSettings from './PromptSettings.vue'
import { settings, configure } from '../stores/session'
import { computed, ref, useId, watch } from 'vue'
import FamilySettings from './FamilySettings.vue'
import ProfileSettings from './ProfileSettings.vue'
import { canUseAI } from '../stores/account'
import { useSubmit } from '../composables/useSubmit'
import AppIcon from './AppIcon.vue'
import AppSelect from './AppSelect.vue'
import ContextSettings from './ContextSettings.vue'
import VisionSettings from './VisionSettings.vue'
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
import PluginCenter from './PluginCenter.vue'
import { aiTabs, labels, type SettingsTab } from '../router/settings'
export type { SettingsTab } from '../router/settings'
const props = defineProps<{ withProfile?: boolean }>()
const tabs = computed<SettingsTab[]>(() => [
  ...(props.withProfile ? ['profile' as const, 'family' as const] : []),
  ...(canUseAI.value ? aiTabs : []),
])
const tab = defineModel<SettingsTab>({ required: true })
defineEmits<{ saved: [] }>()
const id = useId()
const collapsed = ref(false)
const icons = {
  profile: 'profile',
  family: 'users',
  model: 'settings',
  tasks: 'overview',
  assistant: 'assistant',
  context: 'search',
  prompts: 'edit',
  plugins: 'inventory',
} as const

const { error, run } = useSubmit()
function loadSettings() {
  if (canUseAI.value && tab.value !== 'profile' && tab.value !== 'family' && !settings.value) void run(() => configure())
}
watch([tab, canUseAI], loadSettings, { immediate: true })

function navigate(event: KeyboardEvent) {
  if (!['ArrowUp', 'ArrowDown', 'Home', 'End'].includes(event.key)) return
  event.preventDefault()
  const options = tabs.value
  const index = options.indexOf(tab.value)
  const step = event.key === 'ArrowDown' ? 1 : -1
  const next =
    event.key === 'Home'
      ? options[0]
      : event.key === 'End'
        ? options[options.length - 1]
        : options[(index + step + options.length) % options.length]
  tab.value = next
  document.getElementById(id + '-' + next)?.focus()
}
</script>
<template>
  <div class="settings-layout" :class="{ collapsed }">
    <div class="settings-sidebar panel-wash">
      <button
        type="button"
        class="nav-toggle"
        :aria-controls="id + '-tabs'"
        :aria-expanded="!collapsed"
        :aria-label="t('设置') + ' · ' + t(collapsed ? '展开导航栏' : '收起导航栏')"
        @click="collapsed = !collapsed"
      >
        <AppIcon name="right" :size="16" />
      </button>
      <div
        class="settings-tabs"
        :id="id + '-tabs'"
        role="tablist"
        aria-orientation="vertical"
        :aria-label="t('设置')"
        @keydown="navigate"
      >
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
          :title="collapsed ? t(labels[item]) : undefined"
          :aria-label="t(labels[item])"
          @click="tab = item"
        >
          <AppIcon :name="icons[item]" :size="18" />
          <span v-if="!collapsed">{{ t(labels[item]) }}</span>
        </button>
      </div>
    </div>
    <div class="settings-mobile">
      <AppSelect
        v-model="tab"
        :label="t('设置')"
        :options="tabs.map((item) => ({ value: item, label: t(labels[item]) }))"
      />
    </div>
    <div class="settings-content">
      <div
        v-if="withProfile"
        v-show="tab === 'profile'"
        role="tabpanel"
        :id="id + '-panel-profile'"
        :aria-labelledby="id + '-profile'"
      >
        <ProfileSettings />
      </div>
      <FamilySettings v-if="withProfile && tab === 'family'" role="tabpanel"
        :id="id + '-panel-family'" :aria-labelledby="id + '-family'" />
      <template v-if="canUseAI && settings">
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
          <VisionSettings v-if="tab === 'tasks'" />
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
                t(
                  '新回复可查看提示词、记忆和工具数据。仅在当前页面保留最近 20 轮，关闭或换会话即清除。',
                )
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
          <PluginCenter />
        </div>
      </template>
      <template v-else-if="canUseAI && tab !== 'profile' && tab !== 'family'">
        <p v-if="error" role="alert">
          {{ error }}
          <button @click="loadSettings">{{ t('重试') }}</button>
        </p>
        <p v-else>{{ t('加载中') }}</p>
      </template>
    </div>
  </div>
</template>
<style scoped>
.settings-layout {
  display: grid;
  grid-template-columns: clamp(205px, 20vw, 270px) minmax(0, 1fr);
  gap: 24px;
  align-items: start;
  margin-top: 12px;
}
.settings-layout.collapsed {
  grid-template-columns: 72px minmax(0, 1fr);
}
.settings-sidebar {
  position: sticky;
  top: 16px;
  padding: 12px;
  --card-color: #9983ff;
  border: 1px solid var(--line);
  border-radius: 18px;
  min-width: 0;
}
.settings-sidebar .nav-toggle {
  top: 50%;
  transform: translateY(-50%);
  border: 2px solid var(--blue);
  color: var(--blue);
  z-index: 2;
}
.settings-tabs {
  display: grid;
  gap: 5px;
}
.settings-tabs button {
  justify-content: flex-start;
  text-align: left;
  border-radius: 12px;
  padding: 12px;
  min-height: 46px;
  gap: 10px;
  white-space: normal;
  overflow-wrap: anywhere;
  font-weight: 550;
}
.settings-tabs button svg {
  flex: none;
}
.settings-tabs button:hover {
  background: color-mix(in srgb, var(--tint) 60%, transparent);
}
.settings-tabs [aria-selected='true'] {
  background: var(--tint);
  color: var(--blue);
}
.collapsed .settings-tabs button {
  justify-content: center;
  padding: 0;
}
.settings-content {
  min-width: 0;
}
.settings-mobile {
  display: none;
}
@media (prefers-reduced-motion: no-preference) {
  .settings-layout {
    transition: grid-template-columns 180ms ease;
  }
}
@media (max-width: 900px) {
  .settings-layout,
  .settings-layout.collapsed {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }
  .settings-sidebar {
    display: none;
  }
  .settings-mobile {
    display: block;
  }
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
