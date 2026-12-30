<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SettingsTabs, { type SettingsTab } from '../components/SettingsTabs.vue'
import PageHeader from '../components/PageHeader.vue'
import { canUseAI } from '../stores/account'
import { t } from '../i18n'
const route = useRoute()
const router = useRouter()
const tab = computed<SettingsTab>({
  get: () => {
    const value = route.query.tab
    if (!canUseAI.value) return 'profile'
    switch (value) {
      case 'model':
      case 'assistant':
      case 'tasks':
      case 'context':
      case 'plugins':
      case 'prompts':
        return value
      default:
        return 'profile'
    }
  },
  set: (value) => {
    void router.replace({ query: { ...route.query, tab: value === 'profile' ? undefined : value } })
  },
})
watch(
  [canUseAI, () => route.query.tab],
  ([allowed, value]) => {
    if (!allowed && value && value !== 'profile') void router.replace('/settings')
  },
  { immediate: true },
)
</script>
<template>
  <PageHeader :subtitle="t('仅当前账号可用')" />
  <section class="card section">
    <SettingsTabs v-model="tab" with-profile />
  </section>
</template>
