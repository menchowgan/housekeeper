<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import SettingsTabs, { type SettingsTab } from '../components/SettingsTabs.vue'
import PageHeader from '../components/PageHeader.vue'
import { canUseAI } from '../stores/account'
import { currentTab, settingsPath } from '../router/settings'
import { t } from '../i18n'
const route = useRoute()
const router = useRouter()
const tab = computed<SettingsTab>({
  get: () => canUseAI.value || currentTab(route.path) === 'family' ? currentTab(route.path) : 'profile',
  set: value => { void router.push({ path: settingsPath(value), query: route.query }) },
})
watch(canUseAI, allowed => {
  if (!allowed && tab.value !== 'family' && route.name === 'settings') void router.replace(settingsPath('profile'))
})
</script>
<template>
  <PageHeader :subtitle="tab === 'family' ? t('家庭共享') : t('仅当前账号可用')" />
  <section class="card section">
    <SettingsTabs v-model="tab" with-profile />
  </section>
</template>
