<script setup lang="ts">
import { t } from '../i18n'

import { onMounted, ref } from 'vue'
import AppIcon from './AppIcon.vue'
defineProps<{ title: string }>()
defineEmits<{ close: [] }>()
const modal = ref<HTMLDialogElement>()
onMounted(() => modal.value?.showModal())
</script>
<template>
  <dialog ref="modal" :aria-label="title" @close="$emit('close')">
    <div class="between">
      <h2>{{ title }}</h2>
      <button :aria-label="t('关闭')" @click="modal?.close()">
        <AppIcon name="close" />
      </button>
    </div>
    <slot />
  </dialog>
</template>
