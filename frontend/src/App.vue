<script setup lang="ts">
import AppFeedback from './components/AppFeedback.vue'
import AppSelect from './components/AppSelect.vue'
import { t, locale, dark, type Message } from './i18n'

import { watchEffect } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { pages } from './router'
import AppIcon from './components/AppIcon.vue'
import { load, due } from './stores/house'
import { useSubmit } from './composables/useSubmit'
const { busy, error, run } = useSubmit()
run(load)
const router = useRouter(),
  route = useRoute()
function search(event: Event) {
  const q = (event.target as HTMLInputElement).value
  const target = { path: '/items', query: q ? { q } : {} }
  if (route.name === 'inventory') router.replace(target)
  else router.push(target)
}
watchEffect(() => {
  document.title = route.meta.title
    ? t(route.meta.title as Message) + ' · Housekeeper'
    : 'Housekeeper'
})
</script>
<template>
  <aside>
    <div class="brand">
      <img src="./assets/logo.svg" alt="" />
      <span>
        拾居
        <small>HOUSEKEEPER</small>
      </span>
    </div>
    <nav>
      <template v-for="page in pages" :key="page.name">
        <p v-if="page.name === 'overview'">{{ t('工作台') }}</p>
        <p v-if="page.name === 'plan'">{{ t('工具与设置') }}</p>
        <RouterLink :to="page.path" exact-active-class="active" :aria-label="t(page.meta.title)">
          <AppIcon :name="page.name" />
          <span>{{ t(page.meta.title) }}</span>
        </RouterLink>
      </template>
    </nav>
  </aside>
  <header>
    <button @click="router.push('/rooms')">
      <AppIcon name="rooms" />
      {{ t('我的家') }}
      <AppIcon name="down" :size="15" />
    </button>
    <div class="push search">
      <AppIcon name="search" :size="17" />
      <input
        :value="route.query.q || ''"
        :placeholder="t('搜索物品…')"
        :aria-label="t('搜索物品')"
        @input="search"
      />
    </div>
    <AppSelect
      class="language"
      v-model="locale"
      :label="t('语言')"
      :options="[
        { value: 'zh-CN', label: '简体中文' },
        { value: 'en', label: 'English' },
        { value: 'fr', label: 'Français' },
      ]"
    />
    <button
      class="theme"
      :aria-label="dark ? t('切换到浅色主题') : t('切换到暗色主题')"
      @click="dark = !dark"
    >
      <AppIcon :name="dark ? 'sun' : 'moon'" />
    </button>
    <button
      :class="{ bell: due.length }"
      :aria-label="t('到期提醒')"
      @click="router.push('/expiry')"
    >
      <AppIcon name="expiry" />
    </button>
  </header>
  <main>
    <div class="wrap">
      <p v-if="busy">{{ t('加载中') }}</p>
      <div v-else-if="error" role="alert">
        {{ error }}
        <button @click="run(load)">{{ t('重试') }}</button>
      </div>
      <RouterView v-else />
    </div>
  </main>
  <AppFeedback />
</template>
