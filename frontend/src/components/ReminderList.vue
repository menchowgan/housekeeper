<script setup lang="ts">
import { onMounted } from 'vue'
import {
  reminders,
  refreshReminders,
  completeReminder,
  reminderError,
  isDue,
} from '../stores/reminders'
import { t } from '../i18n'
import { useSubmit } from '../composables/useSubmit'
const { run, error, busy } = useSubmit()
onMounted(refreshReminders)
</script>
<template>
  <section class="card section reminders">
    <div class="between">
      <h2>{{ t('自定义提醒') }}</h2>
      <small class="muted">{{ t('北京时间') }}</small>
    </div>
    <p v-if="error || reminderError" role="alert">{{ error || reminderError }}</p>
    <p v-else-if="!reminders.length" class="muted">
      {{ t('试着对 AI 助手说「明晚八点提醒我买牛奶」。') }}
    </p>
    <div class="between row" v-for="r in reminders" :key="r.id">
      <div>
        <strong>{{ r.content }}</strong>
        <small :class="isDue(r) ? 'danger' : 'muted'">
          {{ r.remindAt?.replace('T', ' ').slice(0, 16) || t('未设时间') }}
        </small>
      </div>
      <button class="link" :disabled="busy" @click="run(() => completeReminder(r.id))">
        {{ t('完成并移除') }}
      </button>
    </div>
  </section>
</template>
<style scoped>
.reminders {
  margin-bottom: 16px;
}
.row {
  border-top: 1px solid var(--line);
  padding: 12px 0;
  gap: 10px;
  overflow-wrap: anywhere;
}
.row small {
  display: block;
  margin-top: 5px;
}
.row button {
  flex-shrink: 0;
}
p,
.row {
  margin-top: 12px;
}
</style>
