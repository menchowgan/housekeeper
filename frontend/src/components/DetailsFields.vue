<script setup lang="ts">
import { t } from '../i18n'
const description = defineModel<string | null>('description', { required: true })
const imageUrl = defineModel<string | null>('imageUrl', { required: true })
</script>
<template>
  <label>
    {{ t('描述') }}
    <input v-model.trim="description" maxlength="2000" />
  </label>
  <label>
    {{ t('图片地址') }}
    <input
      type="url"
      pattern="https?://.+"
      v-model.trim="imageUrl"
      maxlength="2048"
      placeholder="https://"
    />
  </label>
</template>
