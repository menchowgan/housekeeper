import { canUseAI, isAdmin } from '../stores/account'
import { account, restored, resetSession } from '../stores/session'
import { createRouter, createWebHistory } from 'vue-router'
import { currentTab, settingsPath } from './settings'
const inventory = () => import('../views/InventoryView.vue')
export const pages = [
  {
    path: '/',
    name: 'overview',
    meta: { title: '家庭概览', access: 'basic' },
    component: () => import('../views/OverviewView.vue'),
  },
  {
    path: '/items',
    name: 'inventory',
    meta: { title: '物品清单', access: 'basic' },
    component: inventory,
  },
  {
    path: '/rooms',
    name: 'rooms',
    meta: { title: '房屋分区', access: 'basic' },
    component: () => import('../views/RoomsView.vue'),
  },
  {
    path: '/expiry',
    name: 'expiry',
    meta: { title: '到期提醒', access: 'basic' },
    component: inventory,
  },
  {
    path: '/plan',
    name: 'plan',
    meta: { title: '房屋平面图', access: 'basic' },
    component: () => import('../views/PlanView.vue'),
  },
  {
    path: '/assistant',
    name: 'assistant',
    meta: { title: 'AI助手', access: 'member' },
    component: () => import('../views/AssistantView.vue'),
  },
  {
    path: '/settings',
    name: 'settings',
    meta: { title: '设置', access: 'basic' },
    component: () => import('../views/SettingsView.vue'),
  },
  {
    path: '/admin/users',
    name: 'users',
    meta: { title: '用户管理', access: 'admin' },
    component: () => import('../views/UsersView.vue'),
  },
  {
    path: '/admin/performance',
    name: 'performance',
    meta: { title: '系统监控', access: 'admin' },
    component: () => import('../views/PerformanceView.vue'),
  },
] as const
export function canVisit(access: unknown) {
  return isAdmin.value || access === 'basic' || (access === 'member' && canUseAI.value)
}

export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    ...pages.map(page => page.name === 'settings'
      ? { ...page, path: '/settings/:section?' }
      : page),
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/AuthView.vue'),
      meta: { title: '账户登录' },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('../views/AuthView.vue'),
      meta: { title: '注册账户' },
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
  scrollBehavior(to, from, saved) {
    return saved ?? (to.path !== from.path ? { top: 0 } : false)
  },
})

router.beforeEach(async (to) => {
  await restored
  if (to.name === 'login' || to.name === 'register') return account.value ? '/' : true
  if (!account.value) return { path: '/login', query: { next: to.fullPath } }
  if (!canVisit(to.meta.access)) return '/'
  if (to.name === 'settings') {
    const { tab, ...query } = to.query
    const path = settingsPath(canUseAI.value || currentTab(to.path, tab) === 'family' ? currentTab(to.path, tab) : 'profile')
    if (to.path !== path || tab !== undefined) return { path, query, hash: to.hash }
  }
})
window.addEventListener('session-expired', () => {
  resetSession()
  router.replace({
    path: '/login',
    query: { next: router.currentRoute.value.path, expired: '1' },
  })
})
