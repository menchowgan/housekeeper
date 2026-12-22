<script setup lang="ts">
import { t, locale, dark, type Message } from './i18n'

import { ref, watchEffect } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { pages } from './router'
import AppIcon from './components/AppIcon.vue'
import AuthDialog from './components/AuthDialog.vue'
import { user, due } from './stores/house'
const router = useRouter(),
  route = useRoute(),
  auth = ref(false)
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
    <button class="account" @click="auth = true">
      <span class="avatar">{{ user[0] }}</span>
      <div>
        {{ user }}
        <br />
        <small>{{ t('个人账户') }}</small>
      </div>
      <span class="push"><AppIcon name="right" :size="16" /></span>
    </button>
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
    <select class="language" v-model="locale" :aria-label="t('语言')">
      <option value="zh-CN">简体中文</option>
      <option value="en">English</option>
      <option value="fr">Français</option>
    </select>
    <button
      class="theme"
      :title="dark ? t('切换到浅色主题') : t('切换到暗色主题')"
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
    <div class="wrap"><RouterView /></div>
  </main>
  <AuthDialog v-if="auth" @close="auth = false" />
</template>
