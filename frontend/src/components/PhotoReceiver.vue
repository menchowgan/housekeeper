<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import QrcodeVue from 'qrcode.vue'
import { request } from '../api/client'
import { t } from '../i18n'
const emit = defineEmits<{ received: [value: string]; cancel: [] }>()
const local = ['localhost', '127.0.0.1', '[::1]', '0.0.0.0'].includes(location.hostname)
const url = ref(''),
  error = ref('')
let ticket = '',
  disposed = false,
  timer: number | undefined
const path = '/assistant/photo/'
function cancel() {
  if (ticket) void request(path + 'cancel', 'POST', { ticket }).catch(() => {})
  ticket = ''
}
async function poll() {
  try {
    const response = await request<{ image?: string }>(path + 'receive', 'POST', { ticket })
    if (disposed) return
    if (response.image) {
      ticket = ''
      emit('received', 'data:image/jpeg;base64,' + response.image)
    } else timer = window.setTimeout(poll, 2000)
  } catch (e) {
    url.value = ''
    error.value = (e as Error).message
  }
}
onMounted(async () => {
  if (local) return
  try {
    const data = await request<{ ticket: string }>(path + 'start', 'POST', {})
    ticket = data.ticket
    if (disposed) {
      cancel()
      return
    }
    url.value = location.origin + '/items#photo=' + ticket
    timer = window.setTimeout(poll, 2000)
  } catch (e) {
    error.value = (e as Error).message
  }
})
onBeforeUnmount(() => {
  disposed = true
  window.clearTimeout(timer)
  cancel()
})
</script>
<template>
  <p v-if="local">{{ t('请用手机也能访问的网站地址打开本页，手机无法连接电脑的 localhost。') }}</p>
  <p v-else-if="error" role="alert" class="danger">{{ error }}</p>
  <template v-else-if="url">
    <QrcodeVue :value="url" :size="176" :margin="4" level="M" />
    <small>{{ t('请用手机浏览器扫码，登录同一账号后发送照片。二维码 3 分钟内有效。') }}</small>
  </template>
  <span v-else>{{ t('加载中') }}</span>
  <button type="button" @click="emit('cancel')">{{ t('返回选图') }}</button>
</template>
