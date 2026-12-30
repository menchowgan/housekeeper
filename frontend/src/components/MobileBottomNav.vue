<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import type { pages as allPages } from '../router'
import { t } from '../i18n'
import AppIcon from './AppIcon.vue'

type Page = (typeof allPages)[number]
const props = defineProps<{ pages: Page[] }>()
const route = useRoute()
const labels = { overview: '概览', inventory: '物品', rooms: '分区', assistant: 'AI助手', expiry: '提醒' } as const
const primary = computed(() => {
  const center = props.pages.some(p => p.name === 'assistant') ? 'assistant' : 'rooms'
  return (['overview', 'inventory', center, 'expiry'] as const).map(name => ({
    page: props.pages.find(p => p.name === name)!,
    label: labels[name],
  }))
})
const tools = computed(() => props.pages.filter(p => !primary.value.some(item => item.page === p)))
const sheet = ref<HTMLDialogElement>()
const open = ref(false)
function close() {
  sheet.value?.close()
  open.value = false
}
function show() {
  sheet.value?.showModal()
  open.value = true
}
const mobile = window.matchMedia('(max-width: 820px)')
mobile.addEventListener('change', close)
onBeforeUnmount(() => mobile.removeEventListener('change', close))
watch(() => route.fullPath, close)
let startY: number | undefined
function startSwipe(e: TouchEvent) {
  startY = e.touches.length === 1 && !sheet.value?.scrollTop ? e.touches[0].clientY : undefined
}
function endSwipe(e: TouchEvent) {
  if (startY !== undefined && e.changedTouches[0].clientY - startY > 55) close()
  startY = undefined
}
</script>

<template>
  <div class="mobile-bar" role="navigation" :aria-label="t('工作台')">
    <RouterLink
      v-for="{ page, label } in primary"
      :key="page.name"
      :to="page.path"
      :aria-label="t(page.meta.title)"
      :class="{ selected: route.name === page.name, ai: page.name === 'assistant' }"
    >
      <span class="nav-glyph"><AppIcon :name="page.name" :size="page.name === 'assistant' ? 26 : 21" /></span>
      {{ t(label) }}
    </RouterLink>
    <button
      :class="{ selected: open || tools.some(p => p.name === route.name) }"
      aria-haspopup="dialog"
      :aria-expanded="open"
      @click="show"
    >
      <span class="nav-glyph"><AppIcon name="more" :size="23" /></span>
      {{ t('更多') }}
    </button>
  </div>
  <Teleport to="body">
    <dialog
      ref="sheet"
      class="tools-sheet"
      :aria-label="t('工具与设置')"
      @close="open = false"
      @click.self="close"
      @touchstart.passive="startSwipe"
      @touchend.passive="endSwipe"
      @touchcancel="startY = undefined"
    >
      <div class="sheet-content">
        <div class="between">
          <h2>{{ t('工具与设置') }}</h2>
          <button :aria-label="t('关闭')" @click="close"><AppIcon name="close" :size="18" /></button>
        </div>
        <div class="tools-grid">
          <RouterLink
            v-for="page in tools"
            :key="page.name"
            :to="page.path"
            :class="{ selected: route.name === page.name }"
            @click="close"
          >
            <span><AppIcon :name="page.name" :size="23" /></span>
            {{ t(page.meta.title) }}
          </RouterLink>
        </div>
      </div>
    </dialog>
  </Teleport>
</template>

<style scoped>
.mobile-bar { display: none; }
@media (max-width: 820px) {
  .mobile-bar {
    display: grid;
    grid-template-columns: repeat(5, minmax(0, 1fr));
    min-height: 66px;
    background: var(--surface);
  }
}
.mobile-bar > *, .tools-grid a {
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 4px;
  text-decoration: none;
  text-align: center;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.2;
  padding: 4px 0;
  background: none;
  border: none;
  box-shadow: none;
}
.mobile-bar .selected, .tools-grid .selected { color: var(--blue); font-weight: 700; }
.nav-glyph { height: 23px; display: grid; place-items: center; }
.ai .nav-glyph {
  width: 48px;
  height: 48px;
  margin-top: -25px;
  border-radius: 50%;
  background: var(--blue);
  color: var(--surface);
  box-shadow: 0 0 0 4px var(--surface), 0 5px 14px #3867eb42;
}
.ai.selected .nav-glyph { box-shadow: 0 0 0 3px var(--surface), 0 0 0 5px var(--blue); }
:global(body:has(.tools-sheet[open])) { overflow: hidden; }
.tools-sheet {
  position: fixed;
  inset: auto 0 0;
  width: 100%;
  max-width: none;
  max-height: 85dvh;
  margin: 0;
  padding: 0;
  border: 0;
  border-radius: 22px 22px 0 0;
  background: var(--surface);
  color: inherit;
  overscroll-behavior: contain;
}
.tools-sheet::backdrop { background: rgb(12 22 40 / 42%); }
.sheet-content { padding: 10px 18px calc(24px + env(safe-area-inset-bottom)); }
.sheet-content::before {
  content: '';
  display: block;
  width: 38px;
  height: 4px;
  border-radius: 4px;
  background: var(--outline);
  margin: 0 auto 10px;
}
.sheet-content h2 { font-size: 17px; margin: 0; }
.tools-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 14px 6px; margin-top: 15px; }
.tools-grid a { justify-content: flex-start; font-size: 13px; gap: 8px; color: inherit; overflow-wrap: anywhere; }
.tools-grid span {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  border-radius: 14px;
  background: var(--tint);
  color: var(--blue);
}
.tools-grid .selected span { background: var(--blue); color: var(--surface); }
@media (prefers-reduced-motion: no-preference) {
  .tools-sheet[open] { animation: rise 200ms ease-out; }
  @keyframes rise { from { transform: translateY(100%); } }
}
</style>
