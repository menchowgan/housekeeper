<script setup lang="ts">
import { computed, ref } from 'vue'
import { account, type Account, type Role } from '../stores/account'
import RecoveryCode from '../components/RecoveryCode.vue'
import PageHeader from '../components/PageHeader.vue'
import AppSelect from '../components/AppSelect.vue'
import { request } from '../api/client'
import { ask, notify } from '../composables/feedback'
import { useSubmit } from '../composables/useSubmit'
import { t, locale } from '../i18n'

const names = { USER: '普通用户', MEMBER: '会员用户', ADMIN: '管理员' } as const
const permissions = {
  USER: '家庭概览、物品与到期筛选、分区、平面图、导入导出',
  MEMBER: '普通用户权限，加 AI 助手与设置、个人插件、自定义提醒',
  ADMIN: '会员权限，加用户管理和系统监控',
} as const
const roles = computed(() =>
  (Object.keys(names) as Role[]).map((value) => ({ value, label: t(names[value]) })),
)
const users = ref<Account[]>([])
const { busy, error, run } = useSubmit()
async function load() {
  users.value = await request<Account[]>('/admin/users')
}
run(load)
async function assign(user: Account, role: Role) {
  if (role === user.role || busy.value) return
  const change = user.username + ' · ' + t(names[user.role]) + ' → ' + t(names[role])
  if (!(await ask(t('确认修改角色'), change))) return
  await run(async () => {
    const updated = await request<Account>('/admin/users/' + user.id + '/role', 'PUT', { role })
    Object.assign(user, updated)
    notify(t('角色已更新'))
  })
}
</script>
<template>
  <PageHeader :subtitle="t('管理账号角色，家庭数据仅本人可见')" />
  <dl class="permissions section">
    <div v-for="role in roles" :key="role.value">
      <dt>{{ role.label }}</dt>
      <dd>{{ t(permissions[role.value]) }}</dd>
    </div>
  </dl>
  <p v-if="error" role="alert">
    {{ error }}
    <button @click="run(load)">{{ t('重试') }}</button>
  </p>
  <section class="card section" :aria-busy="busy">
    <div class="entry headings muted">
      <span>{{ t('用户名') }}</span>
      <span>{{ t('创建时间') }}</span>
      <span>{{ t('状态') }}</span>
      <span>{{ t('角色') }}</span>
    </div>
    <div v-for="user in users" :key="user.id" class="entry">
      <div>
        <strong>{{ user.username }}</strong>
        <RecoveryCode
          v-if="account?.username === 'admin' && user.role !== 'ADMIN' && user.status === 'ACTIVE'"
          :user="user"
          delegated
        />
      </div>
      <time :datetime="user.createdAt">{{ new Date(user.createdAt).toLocaleString(locale) }}</time>
      <span :class="user.status === 'ACTIVE' ? 'muted' : 'danger'">
        {{ user.status === 'ACTIVE' ? t('正常使用') : t('已禁用') }}
      </span>
      <span v-if="user.id === account?.id || user.username === 'admin'">
        {{ t(names[user.role]) }}
      </span>
      <AppSelect
        v-else
        :label="user.username + ' · ' + t('角色')"
        :options="roles"
        :model-value="user.role"
        @update:model-value="assign(user, $event)"
      />
    </div>
  </section>
</template>
<style scoped>
.permissions {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 225px), 1fr));
  gap: 12px;
}
.permissions div {
  border-radius: 12px;
  padding: 14px 16px;
  background: var(--tint);
}
.permissions dt {
  color: var(--blue);
  font-weight: 600;
}
.permissions dd {
  margin: 5px 0 0;
  font-size: 13px;
}
.entry {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 1.3fr 0.7fr minmax(155px, 1fr);
  align-items: center;
  padding: 14px 0;
  gap: 12px;
  overflow-wrap: anywhere;
}
.entry + .entry {
  border-top: 1px solid var(--line);
}
@media (max-width: 760px) {
  .headings {
    display: none;
  }
  .entry {
    grid-template-columns: 1fr 1fr;
  }
  .entry:nth-child(2) {
    border-top: 0;
  }
  time {
    font-size: 12px;
  }
}
</style>
