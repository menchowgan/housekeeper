<script setup lang="ts">
import { useStockStream } from './composables/useStockStream'
import { account, resetSession, configure, settings } from './stores/session'
import { request } from './api/client'
import { notify } from './composables/feedback'
import MobileBottomNav from './components/MobileBottomNav.vue'
import AppBreadcrumb from './components/AppBreadcrumb.vue'
import PasswordDialog from './components/PasswordDialog.vue'
import { computed, ref, watch, watchEffect } from 'vue'
import PhotoSender from './components/PhotoSender.vue'
import AppFeedback from './components/AppFeedback.vue'
import AppSelect from './components/AppSelect.vue'
import { t, locale, dark, type Message } from './i18n'

import { useRouter, useRoute } from 'vue-router'
import { canUseAI, pendingInvites } from './stores/account'
import { profile, displayName } from './stores/profile'
import { pages, canVisit } from './router'
import AppIcon from './components/AppIcon.vue'
import { hasReminders } from './stores/reminders'
import { load, due, rooms, clearOverview, furniture } from './stores/house'
import { useSubmit } from './composables/useSubmit'
const { busy, error, run } = useSubmit()
const compactScreen = window.matchMedia('(max-width: 1100px)')
const compact = ref(compactScreen.matches)
const navPreference = ref<boolean>()
const navCollapsed = computed(() => navPreference.value ?? compact.value)
const navLabel = computed(() => t(navCollapsed.value ? '展开导航栏' : '收起导航栏'))
watchEffect((cleanup) => {
  const update = () => { compact.value = compactScreen.matches }
  compactScreen.addEventListener('change', update)
  cleanup(() => compactScreen.removeEventListener('change', update))
})
watch(() => account.value?.id, (id) => {
  navPreference.value = undefined
  if (!id) return
  try {
    const saved = localStorage.getItem('hk.nav.collapsed.' + id)
    if (saved !== null) navPreference.value = saved === 'true'
  } catch { /* Keep the responsive default. */ }
}, { immediate: true })
function toggleNavigation() {
  navPreference.value = !navCollapsed.value
  try {
    localStorage.setItem('hk.nav.collapsed.' + account.value?.id, String(navPreference.value))
  } catch { /* The toggle still works without storage. */ }
}

const sessionTitle = ref('')
const changingPassword = ref(false)
const menuOpen = ref(false)
const menuRoot = ref<HTMLElement>()
const menuButton = ref<HTMLButtonElement>()
function closeMenu() {
  menuOpen.value = false
  menuButton.value?.focus()
}
watchEffect((cleanup) => {
  if (!menuOpen.value) return
  const outside = (event: Event) => {
    if (!menuRoot.value?.contains(event.target as Node)) menuOpen.value = false
  }
  const desktop = window.matchMedia('(min-width: 821px)')
  const reset = () => { menuOpen.value = false }
  document.addEventListener('pointerdown', outside)
  document.addEventListener('focusin', outside)
  desktop.addEventListener('change', reset)
  cleanup(() => {
    document.removeEventListener('pointerdown', outside)
    document.removeEventListener('focusin', outside)
    desktop.removeEventListener('change', reset)
  })
})
const visiblePages = computed(() =>
  pages.filter((page) => canVisit(page.meta.access)),
)
watch(
  account,
  (user) => {
    sessionTitle.value = ''
    menuOpen.value = false
    if (!user) changingPassword.value = false
    furniture.value = []
    rooms.value = []
    clearOverview()
    if (user) run(() => load(false))
  },
  { immediate: true },
)
useStockStream()
const router = useRouter(),
  route = useRoute()
const transfer = ref('')
watch(() => route.hash, hash => {
  if (route.name === 'inventory' && /^#photo=[0-9a-f-]{36}$/.test(hash)) {
    transfer.value = hash.slice(7)
    void router.replace({ path: route.path, query: route.query })
  }
}, { immediate: true })
watch(
  () => account.value?.role,
  (role) => {
    if (role && route.meta.access && !canVisit(route.meta.access)) void router.replace('/')
  },
)
const config = useSubmit()
watch(
  () => route.name,
  (name) => {
    menuOpen.value = false
    if (name === 'assistant' && canUseAI.value && !settings.value)
      config.run(() => configure())
  },
  { immediate: true },
)
async function signedOut() {
  changingPassword.value = false
  resetSession(true)
  await router.replace('/login')
}
async function passwordChanged() {
  await signedOut()
  notify(t('密码已修改，请重新登录'))
}
async function logout() {
  try {
    await request('/auth/logout', 'POST', {})
    await signedOut()
  } catch {
    notify(t('无法连接服务，请重试'), true)
  }
}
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
  <div v-if="!account" class="guest">
    <RouterView v-if="route.name === 'login' || route.name === 'register'" :key="route.path" />
  </div>
  <template v-else>
    <aside :class="{ 'nav-collapsed': navCollapsed }">
      <div class="brand">
        <img src="./assets/logo.svg" alt="" />
        <span>
          拾居
          <small>HOUSEKEEPER</small>
        </span>
      </div>
      <button
        type="button"
        class="nav-toggle"
        aria-controls="primary-nav"
        :aria-expanded="!navCollapsed"
        :aria-label="navLabel"
        :title="navLabel"
        @click="toggleNavigation"
      >
        <AppIcon name="right" :size="16" />
      </button>
      <nav id="primary-nav">
        <template v-for="page in visiblePages" :key="page.name">
          <p v-if="page.name === 'overview'">{{ t('工作台') }}</p>
          <p v-if="page.name === 'plan'" class="tools-heading">{{ t('工具与设置') }}</p>
          <RouterLink
            :to="page.path"
            :class="{ active: route.name === page.name }"
            :aria-current="route.name === page.name ? 'page' : undefined"
            :aria-label="t(page.meta.title)"
            :title="navCollapsed ? t(page.meta.title) : undefined"
          >
            <AppIcon :name="page.name" />
            <span>{{ t(page.meta.title) }}</span>
          </RouterLink>
        </template>
      </nav>
      <MobileBottomNav :pages="visiblePages" />
    </aside>
    <header>
      <button class="home-link" :aria-label="t('我的家')" :title="t('我的家')" @click="router.push('/rooms')">
        <AppIcon name="rooms" />
        <span>{{ t('我的家') }}</span>
        <AppIcon name="down" :size="15" />
      </button>
      <AppBreadcrumb :session-title="sessionTitle" />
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
        class="desktop-reminder"
        :class="{ bell: due.length || hasReminders }"
        :aria-label="t('到期提醒')"
        @click="router.push('/expiry')"
      >
        <AppIcon name="expiry" />
      </button>
      <div ref="menuRoot" class="account-menu" @keydown.esc="menuOpen && closeMenu()">
        <button
          ref="menuButton"
          class="menu-toggle"
          :title="displayName"
          :class="{ bell: due.length || hasReminders }"
          :aria-label="t('账户菜单')"
          aria-controls="account-actions"
          :aria-expanded="menuOpen"
          @click="menuOpen = !menuOpen"
        >
          <img v-if="profile?.avatar" class="portrait" :src="profile.avatar" alt="" />
          <span v-else class="portrait">{{ Array.from(displayName)[0]?.toUpperCase() }}</span>
          <strong v-if="pendingInvites" :title="t('收到的邀请')" class="invite-count">{{ pendingInvites }}</strong>
          <span class="display-name">{{ displayName }}</span>
          <AppIcon name="down" :size="13" />
        </button>
        <div id="account-actions" v-show="menuOpen" @click="closeMenu">
          <button
            :class="{ bell: due.length || hasReminders }"
            class="mobile-only"
            @click="router.push('/expiry')"
          >
            <AppIcon name="expiry" />
            {{ t('到期提醒') }}
          </button>
          <button v-if="account.role === 'ADMIN'" class="mobile-only" @click="router.push('/admin/performance')">
            <AppIcon name="performance" :size="18" />
            {{ t('系统监控') }}
          </button>
          <button v-if="pendingInvites" @click="router.push('/settings/family')">
            <AppIcon name="users" :size="18" />
            {{ t('收到的邀请') }} ({{ pendingInvites }})
          </button>
          <button class="profile-shortcut" :title="displayName" :aria-label="t('个人资料')" @click="router.push('/settings')">
            <AppIcon name="profile" :size="18" />
            {{ t('个人资料') }}
          </button>
          <button
            class="change-password"
            :title="t('修改密码')"
            :aria-label="t('修改密码')"
            @click="changingPassword = true"
          >
            <AppIcon name="lock" :size="18" />
            <span>{{ t('修改密码') }}</span>
          </button>
          <button :title="account.username" @click="logout">
            <AppIcon name="logout" :size="18" />
            {{ t('退出登录') }}
          </button>
        </div>
      </div>
    </header>
    <PasswordDialog
      v-if="changingPassword"
      @close="changingPassword = false"
      @changed="passwordChanged"
    />
    <main>
      <div v-if="canVisit(route.meta.access)" :class="{ wrap: route.name !== 'settings' }">
        <RouterView v-if="route.name === 'settings' || route.path.startsWith('/admin/')" :key="account.id" />
        <template v-else-if="route.name === 'assistant'">
          <RouterView v-if="settings" :key="account?.id" @session-title="sessionTitle = $event" />
          <div v-else-if="config.error.value" role="alert">
            {{ config.error.value }}
            <button @click="config.run(() => configure())">
              {{ t('重试') }}
            </button>
          </div>
          <p v-else>{{ t('加载中') }}</p>
        </template>
        <p v-else-if="busy">{{ t('加载中') }}</p>
        <div v-else-if="error" role="alert">
          {{ error }}
          <button @click="run(load)">{{ t('重试') }}</button>
        </div>
        <RouterView v-else />
      </div>
    </main>
  </template>
  <PhotoSender v-if="account && canUseAI && transfer" :ticket="transfer" @close="transfer = ''" />
  <AppFeedback />
</template>

<style scoped>
@media (max-width: 1120px) {
  header :deep(.crumbs > :nth-last-child(n+4)) { display: none; }
}
@media (max-width: 820px) {
  #primary-nav { display: none; }
  aside { padding: 0 0 env(safe-area-inset-bottom); z-index: 20; }
  header {
    height: 94px;
    flex-wrap: wrap;
    align-content: center;
  }
}
@media (min-width: 821px) and (max-width: 1580px) {
  header { gap: 6px; padding-inline: 12px; }
  header .search input { width: 96px; }
  .home-link span, .home-link svg:last-child { display: none; }
  .home-link { padding-inline: 6px; }
}
@media (min-width: 821px) and (max-width: 1250px) {
  header .display-name { display: none; }
}
.portrait {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--tint);
  color: var(--blue);
  font-weight: 650;
}
.display-name {
  max-width: 120px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.account-menu {
  position: relative;
  flex: none;
}
.menu-toggle {
  display: inline-flex;
  min-height: 44px;
  gap: 8px;
  padding: 6px 8px;
}
.menu-toggle[aria-expanded='true'] {
  background: var(--tint);
  color: var(--blue);
}
.menu-toggle[aria-expanded='true'] svg {
  transform: rotate(180deg);
}
#account-actions {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  z-index: 50;
  display: grid;
  min-width: 190px;
  padding: 6px;
  background: var(--surface);
  border: 1px solid var(--outline);
  border-radius: 14px;
  box-shadow: 0 10px 30px #11234a24;
}
#account-actions button {
  min-height: 44px;
  justify-content: flex-start;
  padding-right: 26px;
  white-space: nowrap;
}
#account-actions .bell::after {
  top: calc(50% - 5px);
}
#account-actions button:last-child {
  color: #df4954;
}
@media (min-width: 821px) {
  #account-actions .mobile-only,
  .menu-toggle.bell::after {
    display: none;
  }
}
@media (max-width: 820px) {
  .desktop-reminder,
  .display-name {
    display: none;
  }
  .menu-toggle {
    gap: 3px;
    padding: 6px;
  }
}
.guest {
  display: grid;
  min-height: 100dvh;
  align-items: center;
  padding: 20px;
  background: radial-gradient(ellipse at top, var(--tint), transparent 75%);
}
</style>

<style scoped>
.invite-count {
  background: var(--blue);
  color: white;
  font-size: 12px;
  line-height: 20px;
  border-radius: 12px;
  padding: 0 6px;
}
</style>
