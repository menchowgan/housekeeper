<script setup lang="ts">
import FamilyAudit from './FamilyAudit.vue'
import { computed, onMounted, ref } from 'vue'
import { householdChanged } from '../stores/session'
import { request } from '../api/client'
import { account, pendingInvites, type FamilyRole } from '../stores/account'
import { useSubmit } from '../composables/useSubmit'
import { ask, notify } from '../composables/feedback'
import { t } from '../i18n'
import AppSelect from './AppSelect.vue'
import AppIcon from './AppIcon.vue'

interface Person {
  id: number
  username: string
  nickname?: string
  avatar?: string
  role: FamilyRole
}
interface Invitation {
  id: string
  family: string
  username: string
  role: FamilyRole
  expiresAt: number
}
interface Home {
  name: string
  role: FamilyRole
  members: Person[]
  sent: Invitation[]
  received: Invitation[]
}
const labels = {
  OWNER: '家庭所有者',
  MANAGER: '家庭管理员',
  MEMBER: '普通成员',
  GUEST: '只读访客',
} as const
const home = ref<Home>()
const name = ref('')
const username = ref('')
const result = ref<Person>()
const role = ref<FamilyRole>('MEMBER')
const editing = ref(false)
const { busy, error, run } = useSubmit()
const owner = computed(() => home.value?.role === 'OWNER')
const manager = computed(() => owner.value || home.value?.role === 'MANAGER')
const options = computed(() =>
  (['MEMBER', 'GUEST', 'MANAGER'] as const)
    .filter((value) => owner.value || value !== 'MANAGER')
    .map((value) => ({ value, label: t(labels[value]) })),
)
function canEdit(person: Person) {
  return manager.value && person.role !== 'OWNER' && (person.role !== 'MANAGER' || owner.value)
}
async function load() {
  const data = await request<Home>('/family')
  home.value = data
  pendingInvites.value = data.received.length
  name.value = data.name
  editing.value = false
  result.value = undefined
}
onMounted(() => run(load))
function cancelEdit() {
  editing.value = false
  name.value = home.value?.name ?? ''
}
function search() {
  const q = username.value.trim()
  result.value = undefined
  run(async () => {
    const person = await request<Person>('/family/search?username=' + encodeURIComponent(q))
    if (q === username.value.trim()) result.value = person
  })
}
function change(path: string, method: string, data?: object, reload = false) {
  return run(async () => {
    await request('/family' + path, method, data)
    if (reload) {
      householdChanged()
      return
    }
    username.value = ''
    await load()
    notify(t('家庭信息已更新'))
  })
}
async function update(person: Person, next?: FamilyRole) {
  const self = person.id === account.value?.id
  const title = next
    ? t('成员权限') + ' · ' + t(labels[next])
    : self
      ? t('退出家庭')
      : t('移除成员')
  if (
    await ask(title, self ? t('退出后恢复个人数据，共享物品留在原家庭。') : '@' + person.username)
  ) {
    await change(
      '/members/' + person.id,
      next ? 'PUT' : 'DELETE',
      next ? { role: next } : undefined,
      self,
    )
  }
}
async function respond(invite: Invitation, action: 'accept' | 'reject' | 'cancel') {
  if (
    action === 'accept' &&
    !(await ask(
      t('加入家庭') + ' · ' + invite.family,
      t('加入后暂时隐藏个人库存和布局，退出后恢复。其他邀请将失效。'),
    ))
  )
    return
  await change('/invitations/' + invite.id + '/' + action, 'POST', undefined, action === 'accept')
}
</script>
<template>
  <div class="family" :aria-busy="busy">
    <div class="line">
      <h2>{{ t('家庭共享') }}</h2>
      <button class="push" :disabled="busy" @click="run(load)">{{ t('刷新') }}</button>
    </div>
    <p v-if="error" role="alert" class="danger">{{ error }}</p>
    <template v-if="home">
      <div class="banner line">
        <span class="symbol"><AppIcon name="rooms" :size="24" /></span>
        <div class="grow">
          <form v-if="editing" class="line" @submit.prevent="change('', 'PUT', { name })">
            <input v-model.trim="name" :aria-label="t('家庭名称')" required maxlength="48" />
            <button class="primary" :disabled="busy || !name">{{ t('保存') }}</button>
            <button type="button" @click="cancelEdit">
              {{ t('取消') }}
            </button>
          </form>
          <h3 v-else>{{ home.name }}</h3>
          <small>{{ t(labels[home.role]) }} · {{ t('家庭成员') }} {{ home.members.length }}</small>
        </div>
        <button v-if="owner && !editing" @click="editing = true">{{ t('编辑') }}</button>
      </div>
      <p class="muted">{{ t('共享物品、分区和户型。对话、记忆、模型和个人插件设置仅自己可见。') }}</p>
      <FamilyAudit v-if="manager" />
      <section v-if="home.received.length">
        <h3>{{ t('收到的邀请') }}</h3>
        <p v-if="home.members.length > 1" class="muted">
          {{ t('请先退出当前家庭，所有者需先移除其他成员。') }}
        </p>
        <div class="entry line" v-for="inv in home.received" :key="inv.id">
          <div class="grow">
            <b>{{ inv.family }}</b>
            · @{{ inv.username }}
            <small>
              {{ t(labels[inv.role]) }} · {{ new Date(inv.expiresAt).toLocaleDateString() }}
              {{ t('邀请到期') }}
            </small>
          </div>
          <button :disabled="busy" @click="respond(inv, 'reject')">{{ t('拒绝邀请') }}</button>
          <button
            class="primary"
            :disabled="busy || home.members.length > 1"
            @click="respond(inv, 'accept')"
          >
            {{ t('加入家庭') }}
          </button>
        </div>
      </section>
      <section v-if="manager">
        <h3>{{ t('邀请成员') }}</h3>
        <form class="line" @submit.prevent="search">
          <input
            class="grow"
            :aria-label="t('用户名')"
            :placeholder="t('输入完整用户名')"
            v-model="username"
            @input="result = undefined"
            maxlength="64"
            required
          />
          <button class="primary" :disabled="busy || !username.trim()">{{ t('查找用户') }}</button>
        </form>
        <div v-if="result" class="entry line">
          <img v-if="result.avatar" :src="result.avatar" alt="" />
          <div class="grow">
            <b>{{ result.nickname || result.username }}</b>
            <small>@{{ result.username }}</small>
          </div>
          <span v-if="home.members.some((p) => p.id === result?.id)">{{ t('已是家庭成员') }}</span>
          <span v-else-if="home.sent.some((p) => p.username === result?.username)">
            {{ t('等待接受') }}
          </span>
          <template v-else>
            <AppSelect v-model="role" :options="options" :label="t('成员权限')" />
            <button
              class="primary"
              :disabled="busy"
              @click="change('/invitations', 'POST', { username: result.username, role })"
            >
              {{ t('发送邀请') }}
            </button>
          </template>
        </div>
        <small>{{ t('邀请 7 天有效，接受后才可共享。') }}</small>
      </section>
      <section>
        <h3>{{ t('家庭成员') }}</h3>
        <p class="muted">
          {{ t('访客只能查看，成员可管理物品，管理员还可管理分区、布局和普通成员。') }}
        </p>
        <div v-for="person in home.members" :key="person.id" class="entry line">
          <img v-if="person.avatar" :src="person.avatar" alt="" />
          <span v-else class="symbol">
            {{ (person.nickname || person.username).slice(0, 1).toUpperCase() }}
          </span>
          <div class="grow">
            <b>{{ person.nickname || person.username }}</b>
            <small>@{{ person.username }}</small>
          </div>
          <template v-if="canEdit(person)">
            <AppSelect
              :model-value="person.role"
              :options="options"
              :label="t('成员权限')"
              :disabled="busy"
              @update:model-value="update(person, $event)"
            />
            <button class="danger" :disabled="busy" @click="update(person)">
              {{ t('移除成员') }}
            </button>
          </template>
          <span v-else class="badge">{{ t(labels[person.role]) }}</span>
        </div>
        <button
          v-if="!owner"
          class="danger"
          :disabled="busy"
          @click="update(home.members.find((p) => p.id === account?.id)!)"
        >
          {{ t('退出家庭') }}
        </button>
      </section>
      <section v-if="home.sent.length">
        <h3>{{ t('等待接受') }}</h3>
        <div v-for="inv in home.sent" :key="inv.id" class="entry line">
          <div class="grow">
            @{{ inv.username }} · {{ t(labels[inv.role]) }}
            <small>{{ new Date(inv.expiresAt).toLocaleDateString() }} {{ t('邀请到期') }}</small>
          </div>
          <button
            v-if="owner || inv.role !== 'MANAGER'"
            :disabled="busy"
            @click="respond(inv, 'cancel')"
          >
            {{ t('撤销邀请') }}
          </button>
        </div>
      </section>
    </template>
  </div>
</template>
<style scoped>
.family {
  display: grid;
  gap: 18px;
  max-width: 920px;
  overflow-wrap: anywhere;
}
.line {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}
.grow {
  flex: 1 1 144px;
  min-width: 0;
}
.banner {
  background: var(--tint);
  border-radius: 18px;
  padding: 20px;
}
.symbol,
img {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  background: var(--tint);
  border-radius: 50%;
  color: var(--blue);
  object-fit: cover;
  font-weight: 700;
}
.banner .symbol {
  background: var(--blue);
  color: white;
  border-radius: 14px;
}
small {
  display: block;
  color: var(--muted);
  margin-top: 5px;
}
section {
  border-top: 1px solid var(--line);
  padding-top: 18px;
}
section h3 {
  margin: 0 0 12px;
}
.entry {
  padding: 14px 0;
}
.entry + .entry {
  border-top: 1px solid var(--line);
}
.badge {
  color: var(--blue);
  background: var(--tint);
  padding: 6px 12px;
  border-radius: 20px;
  font-size: 13px;
}
p {
  line-height: 1.65;
  margin: 0;
}
.line input {
  width: auto;
  min-width: 0;
}
.entry :deep(.picker) {
  width: 155px;
}
@media (max-width: 600px) {
  .entry .grow {
    flex-basis: calc(100% - 60px);
  }
  .line {
    gap: 8px;
  }
  .banner {
    padding: 12px;
  }
}
</style>
