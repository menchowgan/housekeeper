<script setup lang="ts">
import { t } from '../i18n'

import { ref, reactive } from 'vue'
import { settings } from '../stores/house'
import PageHeader from '../components/PageHeader.vue'
import AuthDialog from '../components/AuthDialog.vue'
const draft = reactive({ ...settings.value }),
  saved = ref(false),
  auth = ref(false)
function save() {
  settings.value = { ...draft }
  saved.value = true
}
</script>
<template>
  <PageHeader :subtitle="t('仅作界面演示，请勿填写真实密钥')" />
  <section class="card section" style="max-width: 650px">
    <form @submit.prevent="save" @input="saved = false">
      <label>
        {{ t('API Key') }}
        <input
          type="password"
          autocomplete="off"
          :placeholder="t('仅输入模拟值')"
          v-model="draft.key"
        />
      </label>
      <label>
        {{ t('最大上下文（tokens）') }}
        <input v-model.number="draft.context" type="number" min="1" required />
      </label>
      <label>
        {{ t('Temperature（0–2）') }}
        <input
          v-model.number="draft.temperature"
          type="number"
          min="0"
          max="2"
          step=".1"
          required
        />
      </label>
      <label>
        {{ t('对话压缩轮数') }}
        <input v-model.number="draft.rounds" type="number" min="1" required />
      </label>
      <button class="primary">
        {{ saved ? t('已保存到本次预览') : t('保存设置') }}
      </button>
    </form>
    <button @click="auth = true">{{ t('账户登录 / 注册') }}</button>
    <AuthDialog v-if="auth" @close="auth = false" />
  </section>
</template>
