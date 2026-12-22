<script setup lang="ts">
import { useRouter } from 'vue-router'
import { watch, onUnmounted } from 'vue'
import BaseDialog from './BaseDialog.vue'
import AppIcon from './AppIcon.vue'
import { question, notice } from '../composables/feedback'
import { t, locale } from '../i18n'
watch(locale, () => {
  notice.value = undefined
})
const remove = useRouter().beforeEach(() => {
  question.value?.finish(false)
})
onUnmounted(remove)
</script>
<template>
  <BaseDialog v-if="question" :title="question.title" alert @close="question.finish(false)">
    <div class="question">
      <span class="symbol"><AppIcon name="warning" /></span>
      <p>{{ question.message }}</p>
    </div>
    <div class="actions">
      <button type="button" data-initial @click="question.finish(false)">{{ t('取消') }}</button>
      <button type="button" class="destructive" @click="question.finish(true)">
        {{ question.title }}
      </button>
    </div>
  </BaseDialog>
  <Teleport to="body">
    <Transition name="toast">
      <div
        v-if="notice"
        class="notice"
        :class="{ negative: notice.error }"
        :role="notice.error ? 'alert' : 'status'"
      >
        <span class="symbol">
          <AppIcon :name="notice.error ? 'warning' : 'check'" :size="18" />
        </span>
        {{ notice.message }}
        <button class="icon-button" :aria-label="t('关闭')" @click="notice = undefined">
          <AppIcon name="close" :size="16" />
        </button>
      </div>
    </Transition>
  </Teleport>
</template>
