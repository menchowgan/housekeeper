<script setup lang="ts">
import { ref } from 'vue'
import { request } from '../api/client'
import { passwordHint, strongPassword } from '../composables/password'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
import { account } from '../stores/account'
import RecoveryCode from './RecoveryCode.vue'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ loginName?: string }>()
const recovering = props.loginName !== undefined
const code = ref('')
const username = ref(props.loginName ?? '')
const emit = defineEmits<{ close: []; changed: [username: string] }>()
const currentPassword = ref('')
const newPassword = ref('')
const confirmation = ref('')
const { busy, error, run } = useSubmit()

async function submit() {
  if (!strongPassword(newPassword.value)) throw new Error(t(passwordHint))
  if (newPassword.value !== confirmation.value) throw new Error(t('两次输入的新密码不一致'))
  if (recovering) {
    await request('/auth/recover', 'PUT', {
      username: username.value.trim(),
      code: code.value.trim(),
      newPassword: newPassword.value,
    })
  } else {
    if (currentPassword.value === newPassword.value) throw new Error(t('新密码不能与当前密码相同'))
    await request('/auth/password', 'PUT', {
      currentPassword: currentPassword.value,
      newPassword: newPassword.value,
    })
  }
  emit('changed', username.value.trim())
}
</script>
<template>
  <BaseDialog :title="recovering ? t('找回密码') : t('修改密码')" @close="!busy && emit('close')">
    <p class="muted">{{ t('修改后需在所有设备上重新登录') }}</p>
    <p v-if="recovering" class="muted">{{ t('在已登录设备的「修改密码」中生成找回码，普通用户也可联系系统管理员核实身份后获取。') }}</p>
    <form @submit.prevent="run(submit)">
      <label v-if="loginName !== undefined">
        {{ t('用户名') }}
        <input v-model="username" :disabled="busy" required maxlength="64" autocomplete="username" />
      </label>
      <input v-else type="hidden" autocomplete="username" :value="account?.username" />
      <label v-if="recovering">
        {{ t('找回码') }}
        <input v-model="code" required maxlength="64" autocomplete="one-time-code" :disabled="busy" />
      </label>
      <label v-else>
        {{ t('当前密码') }}
        <input
          type="password"
          autocomplete="current-password"
          v-model="currentPassword"
          required
          maxlength="128"
          :disabled="busy"
        />
      </label>
      <label>
        {{ t('新密码') }}
        <input
          type="password"
          autocomplete="new-password"
          v-model="newPassword"
          required
          minlength="8"
          maxlength="128"
          :placeholder="t(passwordHint)"
          :disabled="busy"
        />
      </label>
      <p class="muted">{{ t(passwordHint) }}</p>
      <label>
        {{ t('确认新密码') }}
        <input
          type="password"
          autocomplete="new-password"
          v-model="confirmation"
          required
          minlength="8"
          maxlength="128"
          :disabled="busy"
        />
      </label>
      <p v-if="error" class="danger" role="alert">{{ error }}</p>
      <button class="primary" :disabled="busy">{{ busy ? t('加载中') : recovering ? t('重设密码') : t('修改密码') }}</button>
    </form>
    <RecoveryCode v-if="!recovering && account" :user="account" />
  </BaseDialog>
</template>
