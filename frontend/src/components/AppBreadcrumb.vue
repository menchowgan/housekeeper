<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { t } from '../i18n'
import { currentTab, labels, settingsPath } from '../router/settings'
import { pages } from '../router'
import AppIcon from './AppIcon.vue'

const props = defineProps<{ sessionTitle: string }>()
const route = useRoute()
const crumbs = computed(() => {
  const page = pages.find(p => p.name === route.name)
  if (!page) return []
  const tools = pages.indexOf(page) >= pages.findIndex(p => p.name === 'plan')
  const result: { label: string; path?: string }[] = []
  if (page.name !== 'assistant') {
    result.push({ label: t(tools ? '工具与设置' : '工作台'), path: tools ? '/plan' : '/' })
  }
  result.push({ label: t(page.meta.title), path: page.name === 'settings' ? settingsPath('profile') : page.path })
  if (page.name === 'settings') result.push({ label: t(labels[currentTab(route.path)]) })
  if (page.name === 'assistant' && props.sessionTitle) result.push({ label: props.sessionTitle })
  return result
})
</script>

<template>
  <div class="crumbs" role="navigation" :aria-label="t('当前位置')">
    <template v-for="(crumb, i) in crumbs" :key="i">
      <AppIcon v-if="i" name="right" :size="13" />
      <strong v-if="i === crumbs.length - 1" aria-current="page" :title="crumb.label">{{ crumb.label }}</strong>
      <RouterLink v-else-if="crumb.path && crumb.path !== route.path" :to="crumb.path" :title="crumb.label">{{ crumb.label }}</RouterLink>
      <span v-else>{{ crumb.label }}</span>
    </template>
  </div>
</template>

<style scoped>
.crumbs {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 6px;
  font-size: 13px;
  color: var(--muted);
}
.crumbs :is(a, span, strong) {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.crumbs a { color: inherit; text-decoration: none; }
.crumbs a:hover { text-decoration: underline; }
.crumbs strong, .crumbs a:hover { color: var(--blue); }
.crumbs strong { font-size: 14px; flex-shrink: 0.5; max-width: 75%; }
@media (max-width: 820px) {
  .crumbs { order: 10; flex: 0 0 100%; height: 32px; }
}
</style>
