<script setup lang="ts">
import { ref } from 'vue'
import PhotoSource from './PhotoSource.vue'
import BaseDialog from './BaseDialog.vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
const props = defineProps<{ ticket: string }>()
const emit = defineEmits<{ close: [] }>()
const image = ref(''),
  active = ref(false),
  sent = ref(false)
const { run, busy, error } = useSubmit()
function send() {
  run(async () => {
    await request('/assistant/photo/upload', 'POST', {
      ticket: props.ticket,
      image: image.value.split(',')[1],
    })
    image.value = ''
    sent.value = true
  })
}
</script>
<template>
  <BaseDialog :title="t('发送照片到电脑')" @close="emit('close')">
    <p v-if="sent" role="status">{{ t('照片已发送，请回到电脑核对并开始识别。') }}</p>
    <template v-else>
      <PhotoSource mobile-only v-model="image" v-model:active="active" :disabled="busy" />
      <p v-if="error" class="danger" role="alert">{{ error }}</p>
      <button class="primary" type="button" :disabled="active || busy || !image" @click="send">
        {{ t('发送照片到电脑') }}
      </button>
    </template>
  </BaseDialog>
</template>
