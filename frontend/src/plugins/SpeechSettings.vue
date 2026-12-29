<script setup lang="ts">
import { onBeforeUnmount } from 'vue'
import { t } from '../i18n'
import AppSelect from '../components/AppSelect.vue'
import { playing, rate, rates, speak, stop } from './speech'
onBeforeUnmount(() => {
  if (playing.value === -1) stop()
})
</script>
<template>
  <div class="speech-settings">
    <span>{{ t('语速') }}</span>
    <AppSelect
      v-model="rate"
      :label="t('语速')"
      :options="rates.map((value) => ({ value, label: value + '×' }))"
    />
    <button
      type="button"
      class="link"
      @click="playing === -1 ? stop() : speak(t('你好，我是你的家庭助手。语音播报已开启。'), -1)"
    >
      {{ playing === -1 ? t('停止朗读') : t('试听') }}
    </button>
  </div>
</template>
<style scoped>
.speech-settings {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 14px;
}
.speech-settings .picker {
  flex: 1;
  min-width: 100px;
}
</style>
