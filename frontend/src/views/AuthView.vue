<script setup lang="ts">
import { computed, ref } from 'vue'
import { pages } from '../router'
import { useRouter, useRoute } from 'vue-router'
import { authenticate } from '../stores/session'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'

const route = useRoute(),
  router = useRouter()
const registering = computed(() => route.name === 'register')
const username = ref(''),
  password = ref('')
const { busy, error, run } = useSubmit()
async function submit() {
  await authenticate(registering.value, username.value.trim(), password.value)
  password.value = ''
  const next = route.query.next
  const safe = typeof next === 'string' && pages.some((page) => page.path === next.split(/[?#]/)[0])
  await router.replace(safe ? next : '/')
}
</script>
<template>
  <section class="card auth">
    <img src="../assets/logo.svg" alt="" width="48" />
    <h1>{{ registering ? t('注册账户') : t('账户登录') }}</h1>
    <p class="muted" v-if="route.query.expired">
      {{ t('会话已过期，请重新登录') }}
    </p>
    <form @submit.prevent="run(submit)">
      <label>
        {{ t('用户名') }}
        <input v-model="username" required maxlength="64" autocomplete="username" />
      </label>
      <label>
        {{ t('密码') }}
        <input
          v-model="password"
          type="password"
          required
          :minlength="registering ? 8 : 1"
          maxlength="128"
          :placeholder="registering ? t('8 至 128 个字符') : t('密码')"
          :autocomplete="registering ? 'new-password' : 'current-password'"
        />
      </label>
      <p role="alert" v-if="error">{{ error }}</p>
      <button class="primary" :disabled="busy || !username.trim()">
        {{ busy ? t('加载中') : registering ? t('注册') : t('登录') }}
      </button>
    </form>
    <RouterLink
      :to="{
        path: registering ? '/login' : '/register',
        query: { next: route.query.next },
      }"
    >
      {{ registering ? t('已有账户，去登录') : t('创建新账户') }}
    </RouterLink>
  </section>
</template>
<style scoped>
.auth {
  width: min(100%, 410px);
  margin: clamp(12px, 8vh, 96px) auto;
  padding: clamp(20px, 4vw, 38px);
  text-align: center;
}
.auth form {
  text-align: left;
  margin: 24px 0 18px;
}
.auth a {
  color: var(--blue);
  text-decoration: none;
}
.auth h1 {
  margin-top: 12px;
}
</style>
