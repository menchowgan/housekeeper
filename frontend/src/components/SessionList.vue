<script setup lang="ts">
import { computed, ref, onBeforeUnmount, onMounted, watch, nextTick } from 'vue'
import { t } from '../i18n'
import AppIcon from './AppIcon.vue'

export interface Session {
  id: string
  title: string
  updatedAt: number
}
const props = defineProps<{
  compact?: boolean
  sessions: Session[]
  current: string
  locked: boolean
}>()
const emit = defineEmits<{ create: []; select: [id: string]; remove: [session: Session] }>()
const menu = ref('')
watch(
  () => props.compact,
  () => {
    menu.value = ''
    fallback.value = ''
  },
)
const copied = ref('')
const fallback = ref('')
const list = ref<HTMLElement>()
const now = ref(Date.now())
const clock = window.setInterval(() => (now.value = Date.now()), 60000)
let timer: number | undefined
function escapeMenu(event: KeyboardEvent) {
  if (menu.value) event.stopPropagation()
  menu.value = ''
}
function remove(item: Session) {
  menu.value = ''
  emit('remove', item)
}
function outside(e: Event) {
  if (!(e.target as Element).closest('.session-actions')) menu.value = ''
}
onMounted(() => document.addEventListener('pointerdown', outside))
onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', outside)
  window.clearInterval(clock)
  window.clearTimeout(timer)
})
watch(
  [() => props.current, () => props.compact],
  async () => {
    await nextTick()
    list.value?.querySelector('.selected')?.scrollIntoView({ block: 'nearest' })
  },
  { immediate: true },
)
const groups = computed(() => {
  const date = new Date(now.value)
  const today = date.setHours(0, 0, 0, 0)
  const yesterday = date.setDate(date.getDate() - 1)
  const result = (['今天', '昨天', '更早'] as const).map((label) => ({
    label,
    rows: [] as Session[],
  }))
  for (const session of props.sessions) {
    result[session.updatedAt >= today ? 0 : session.updatedAt >= yesterday ? 1 : 2].rows.push(
      session,
    )
  }
  return result.filter((group) => group.rows.length)
})
async function copy(id: string) {
  menu.value = ''
  fallback.value = ''
  try {
    await navigator.clipboard.writeText(id)
    copied.value = id
    window.clearTimeout(timer)
    timer = window.setTimeout(() => (copied.value = ''), 1600)
  } catch {
    fallback.value = id
  }
}
</script>
<template>
  <div class="sessions" :class="{ compact }" @keydown.esc="escapeMenu">
    <button
      class="primary create"
      :aria-label="t('新建会话')"
      :title="compact ? t('新建会话') : undefined"
      :disabled="locked"
      @click="emit('create')"
    >
      <AppIcon name="plus" :size="18" />
      <span v-if="!compact">{{ t('新建会话') }}</span>
    </button>
    <div ref="list" class="entries">
      <template v-if="compact">
        <button
          v-for="item in sessions"
          :key="item.id"
          class="shortcut"
          :class="{ selected: current === item.id }"
          :aria-current="current === item.id ? 'true' : undefined"
          :title="item.title || t('新建会话')"
          :aria-label="item.title || t('新建会话')"
          :disabled="locked"
          @click="emit('select', item.id)"
        >
          {{ Array.from(item.title.trim() || t('新建会话'))[0] }}
        </button>
      </template>
      <template v-else>
        <p v-if="!sessions.length" class="muted">{{ t('暂无会话') }}</p>
        <section v-for="group in groups" :key="group.label">
          <h3 class="muted">{{ t(group.label) }}</h3>
          <div
            v-for="item in group.rows"
            :key="item.id"
            class="entry"
            :class="{ selected: current === item.id }"
          >
            <button
              class="pick"
              :aria-current="current === item.id ? 'true' : undefined"
              :title="item.title || t('新建会话')"
              :disabled="locked"
              @click="emit('select', item.id)"
            >
              <span>{{ item.title || t('新建会话') }}</span>
            </button>
            <button
              class="identifier muted"
              :title="item.id"
              :aria-label="t('复制会话 ID') + ' ' + item.id"
              @click="copy(item.id)"
            >
              <span aria-live="polite">
                {{ copied === item.id ? t('已复制') : 'ID: ' + item.id.slice(0, 8) }}
              </span>
            </button>
            <div class="session-actions">
              <button
                class="more"
                :aria-label="t('会话操作')"
                :aria-expanded="menu === item.id"
                :disabled="locked"
                @click="menu = menu === item.id ? '' : item.id"
              >
                •••
              </button>
              <div v-if="menu === item.id" class="options">
                <button @click="copy(item.id)">{{ t('复制会话 ID') }}</button>
                <button :disabled="locked" @click="remove(item)">
                  {{ t('删除会话') }}
                </button>
              </div>
            </div>
            <input
              v-if="fallback === item.id"
              readonly
              :value="item.id"
              aria-label="Session ID"
              @focus="($event.target as HTMLInputElement).select()"
            />
          </div>
        </section>
      </template>
    </div>
  </div>
</template>
<style scoped>
.sessions {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  gap: 6px;
}
.compact .create,
.shortcut {
  width: 40px;
  height: 40px;
  flex: none;
  padding: 0;
  margin-inline: auto;
  justify-content: center;
}
.shortcut {
  display: flex;
  border: 0;
  background: transparent;
  color: var(--muted);
  margin-block: 5px;
  border-radius: 12px;
}
.shortcut.selected,
.shortcut:hover {
  color: var(--blue);
  background: var(--tint);
}
.create {
  width: 100%;
  justify-content: center;
  gap: 6px;
}
.entries {
  overflow: auto;
  min-height: 0;
  scrollbar-width: thin;
}
.entries > p {
  text-align: center;
  font-size: 13px;
  margin: 24px 0;
}
h3 {
  font-size: 12px;
  margin: 18px 10px 8px;
  font-weight: 600;
}
.entry {
  position: relative;
  border-radius: 12px;
  margin-bottom: 4px;
  padding: 9px 8px 7px 12px;
}
.entry:hover {
  background: color-mix(in srgb, var(--tint) 60%, transparent);
}
.entry.selected {
  background: var(--tint);
  color: var(--blue);
}
.entry button {
  border: 0;
  box-shadow: none;
  background: transparent;
  min-height: 0;
  padding: 0;
  color: inherit;
}
.pick {
  width: calc(100% - 32px);
  display: block;
  text-align: left;
  font-size: 14px;
  font-weight: 550;
}
.pick span {
  display: block;
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  line-height: 22px;
}
.entry .identifier {
  display: block;
  font:
    12px/21px ui-monospace,
    monospace;
  color: var(--muted);
}
.identifier:hover {
  text-decoration: underline;
}
.more {
  position: absolute;
  right: 6px;
  top: 9px;
  width: 30px;
  height: 30px;
  font-size: 11px;
  letter-spacing: 1px;
}
@media (hover: hover) and (pointer: fine) {
  .entry:not(:hover):not(:focus-within) .more[aria-expanded='false'] {
    opacity: 0;
  }
}
.options {
  display: grid;
  margin-top: 6px;
  border-top: 1px solid var(--outline);
  padding-top: 4px;
}
.options button {
  font-size: 13px;
  min-height: 32px;
  justify-content: start;
  padding-left: 6px;
}
.options button:last-child {
  color: var(--danger, #c43d50);
}
.options button:hover,
.entry .more:hover {
  background: var(--surface);
}
.entry input {
  width: 100%;
  font-size: 12px;
}
@media (max-width: 900px) {
  .sessions {
    height: auto;
    margin-top: 16px;
  }
  .entries {
    max-height: 55dvh;
  }
}
</style>
