<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SettingsTabs, { type SettingsTab } from '../components/SettingsTabs.vue'
import PageHeader from '../components/PageHeader.vue'
import { t } from '../i18n'
const route = useRoute()
const router = useRouter()
const tab = computed<SettingsTab>({
  get: () =>
    route.query.tab === 'assistant' ||
    route.query.tab === 'tasks' ||
    route.query.tab === 'context' ||
    route.query.tab === 'plugins' ||
    route.query.tab === 'prompts'
      ? route.query.tab
      : 'model',
  set: (value) => {
    void router.replace({ query: { ...route.query, tab: value === 'model' ? undefined : value } })
  },
})
</script>
<template>
  <PageHeader :subtitle="t('仅当前账号可用')" />
  <section class="card section" :style="{ maxWidth: tab === 'prompts' ? '1120px' : '650px' }">
    <SettingsTabs v-model="tab" />
  </section>
</template>
