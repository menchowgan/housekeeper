<script setup lang="ts">
import { computed, ref } from 'vue'
import BaseDialog from './BaseDialog.vue'
import AppIcon from './AppIcon.vue'
import { t, locale } from '../i18n'
const value = defineModel<string | null>({ required: true })
const open = ref(false)
const cursor = ref(new Date())
function show() {
  cursor.value = value.value ? new Date(value.value + 'T12:00:00') : new Date()
  open.value = true
}
function iso(d: Date) {
  return [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, '0'),
    String(d.getDate()).padStart(2, '0'),
  ].join('-')
}
const weekdays = computed(() =>
  Array.from({ length: 7 }, (_, i) =>
    new Date(2024, 0, i + 1).toLocaleDateString(locale.value, { weekday: 'short' }),
  ),
)
const dates = computed(() => {
  const year = cursor.value.getFullYear(),
    month = cursor.value.getMonth()
  const offset = (new Date(year, month, 1).getDay() + 6) % 7
  return Array.from({ length: 42 }, (_, i) => new Date(year, month, i + 1 - offset, 12))
})
function shift(n: number) {
  const d = new Date(cursor.value.getFullYear(), cursor.value.getMonth() + n, 1)
  if (d.getFullYear() >= 1000 && d.getFullYear() <= 9999) cursor.value = d
}
function choose(day: Date | null) {
  value.value = day ? iso(day) : null
  open.value = false
}
</script>
<template>
  <button class="control" type="button" @click="show" aria-haspopup="dialog">
    {{ value ? new Date(value + 'T12:00:00').toLocaleDateString(locale) : t('选择日期') }}
    <AppIcon name="calendar" :size="18" />
  </button>
  <BaseDialog v-if="open" :title="t('选择日期')" @close="open = false">
    <div class="month">
      <button type="button" :aria-label="t('上一年')" @click="shift(-12)">«</button>
      <button type="button" :aria-label="t('上个月')" @click="shift(-1)">‹</button>
      <b>{{ cursor.toLocaleDateString(locale, { month: 'long', year: 'numeric' }) }}</b>
      <button type="button" :aria-label="t('下个月')" @click="shift(1)">›</button>
      <button type="button" :aria-label="t('下一年')" @click="shift(12)">»</button>
    </div>
    <div class="calendar">
      <small v-for="day in weekdays" :key="day">{{ day }}</small>
      <button
        v-for="day in dates"
        :key="iso(day)"
        type="button"
        :aria-label="iso(day)"
        :data-initial="iso(day) === (value || iso(new Date())) ? true : undefined"
        :aria-pressed="iso(day) === value"
        :class="{
          other: day.getMonth() !== cursor.getMonth(),
          today: iso(day) === iso(new Date()),
        }"
        @click="choose(day)"
      >
        {{ day.getDate() }}
      </button>
    </div>
    <div class="between">
      <button type="button" @click="choose(null)">{{ t('清除') }}</button>
      <button type="button" class="link" @click="choose(new Date())">{{ t('今天') }}</button>
    </div>
  </BaseDialog>
</template>
