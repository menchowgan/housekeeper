<script setup lang="ts">
import { t, type Message } from '../i18n'

defineProps<{ subtitle: string }>()
</script>
<template>
  <div class="between">
    <div>
      <h1>{{ t($route.meta.title as Message) }}</h1>
      <p class="muted">{{ subtitle }}</p>
    </div>
    <slot />
  </div>
</template>
