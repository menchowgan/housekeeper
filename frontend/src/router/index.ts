import { createRouter, createWebHistory } from 'vue-router'
const inventory = () => import('../views/InventoryView.vue')
export const pages = [
  {
    path: '/',
    name: 'overview',
    meta: { title: '家庭概览' },
    component: () => import('../views/OverviewView.vue'),
  },
  {
    path: '/items',
    name: 'inventory',
    meta: { title: '物品清单' },
    component: inventory,
  },
  {
    path: '/rooms',
    name: 'rooms',
    meta: { title: '房屋分区' },
    component: () => import('../views/RoomsView.vue'),
  },
  {
    path: '/expiry',
    name: 'expiry',
    meta: { title: '到期提醒' },
    component: inventory,
  },
  {
    path: '/plan',
    name: 'plan',
    meta: { title: '房屋平面图' },
    component: () => import('../views/PlanView.vue'),
  },
  {
    path: '/settings',
    name: 'settings',
    meta: { title: '模型设置' },
    component: () => import('../views/SettingsView.vue'),
  },
] as const
export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [...pages, { path: '/:pathMatch(.*)*', redirect: '/' }],
  scrollBehavior(to, from, saved) {
    return saved ?? (to.path !== from.path ? { top: 0 } : false)
  },
})
