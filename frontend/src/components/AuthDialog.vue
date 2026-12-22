<script setup lang="ts">
import { t } from '../i18n'

import { ref } from 'vue'
import { user } from '../stores/house'
import BaseDialog from './BaseDialog.vue'
const emit = defineEmits<{ close: [] }>()
const signup = ref(false),
  name = ref(user.value)
function toggle() {
  signup.value = !signup.value
  name.value = signup.value ? '' : user.value
}
function submit() {
  if (name.value) {
    user.value = name.value
    emit('close')
  }
}
</script>
<template>
  <BaseDialog :title="signup ? t('注册账户') : t('账户登录')" @close="emit('close')">
    <form @submit.prevent="submit">
      <p class="muted">{{ t('模拟体验，请使用虚构信息。') }}</p>
      <label>
        {{ t('昵称') }}
        <input v-model.trim="name" maxlength="8" required />
      </label>
      <label>
        {{ t('密码') }}
        <input type="password" required autocomplete="off" />
      </label>
      <button type="button" class="link" @click="toggle">
        {{ signup ? t('已有账户，去登录') : t('创建新账户') }}
      </button>
      <button class="primary">
        {{ signup ? t('注册') : t('登录') }}
      </button>
    </form>
  </BaseDialog>
</template>
