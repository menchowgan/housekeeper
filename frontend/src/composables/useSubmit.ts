import { ref } from 'vue'
import { t } from '../i18n'
export function useSubmit() {
  const busy = ref(false),
    error = ref('')
  async function run(task: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
      await task()
    } catch (e) {
      error.value = e instanceof Error ? e.message : t('无法连接服务，请重试')
    } finally {
      busy.value = false
    }
  }
  return { busy, error, run }
}
