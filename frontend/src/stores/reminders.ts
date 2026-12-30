import { ref, computed, watch } from 'vue'
import { account, canUseAI } from './account'
import { request } from '../api/client'
import { notify } from '../composables/feedback'
import { t } from '../i18n'
interface Reminder {
  id: number
  content: string
  remindAt: string | null
}
export const reminders = ref<Reminder[]>([])
export const reminderError = ref('')
const now = ref(Date.now())
export const isDue = (r: Reminder) => !!r.remindAt && Date.parse(r.remindAt + '+08:00') <= now.value
export const hasReminders = computed(() => reminders.value.some((r) => !r.remindAt || isDue(r)))
let revision = 0
export async function refreshReminders() {
  if (!canUseAI.value) return
  const seq = ++revision
  try {
    const rows = await request<Reminder[]>('/reminders')
    if (seq !== revision) return
    reminders.value = rows
    reminderError.value = ''
  } catch (e) {
    if (seq === revision)
      reminderError.value = e instanceof Error ? e.message : t('无法连接服务，请重试')
  }
}
export async function completeReminder(id: number) {
  await request('/reminders/' + id, 'DELETE')
  revision++
  reminders.value = reminders.value.filter((r) => r.id !== id)
}
watch(
  () => canUseAI.value ? account.value?.id : undefined,
  (id, _, cleanup) => {
    revision++
    reminders.value = []
    reminderError.value = ''
    if (!id) return
    void refreshReminders()
    const timer = setInterval(() => {
      const previous = now.value
      now.value = Date.now()
      const due = reminders.value.filter(
        (r) => isDue(r) && Date.parse(r.remindAt! + '+08:00') > previous,
      )
      if (due.length) notify(t('自定义提醒') + ' · ' + due.map((r) => r.content).join('、'))
    }, 15000)
    window.addEventListener('focus', refreshReminders)
    cleanup(() => {
      clearInterval(timer)
      window.removeEventListener('focus', refreshReminders)
    })
  },
  { immediate: true },
)
