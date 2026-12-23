<script setup lang="ts">
import { ref } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
import { account } from '../stores/account'
import BaseDialog from './BaseDialog.vue'

const emit = defineEmits<{ close: []; changed: [] }>()
const currentPassword = ref('')
const newPassword = ref('')
const confirmation = ref('')
const { busy, error, run } = useSubmit()

async function submit() {
  if (!newPassword.value.trim()) throw new Error(t('请检查填写内容'))
  if (newPassword.value !== confirmation.value) throw new Error(t('两次输入的新密码不一致'))
  if (currentPassword.value === newPassword.value) throw new Error(t('新密码不能与当前密码相同'))
  await request('/auth/password', 'PUT', {
    currentPassword: currentPassword.value,
    newPassword: newPassword.value,
  })
  emit('changed')
}
</script>
<template>
  <BaseDialog :title="t('修改密码')" @close="!busy && emit('close')">
    <p class="muted">{{ t('修改后需在所有设备上重新登录') }}</p>
    <form @submit.prevent="run(submit)">
      <input type="hidden" autocomplete="username" :value="account?.username" />
      <label>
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
          :placeholder="t('8 至 128 个字符')"
          :disabled="busy"
        />
      </label>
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
      <button class="primary" :disabled="busy">{{ busy ? t('加载中') : t('修改密码') }}</button>
    </form>
  </BaseDialog>
</template>
