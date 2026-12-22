import { ref, shallowRef } from 'vue'
import { t } from '../i18n'
export const question = shallowRef<{
  title: string
  message: string
  finish: (answer: boolean) => void
}>()
export function ask(title: string, message: string) {
  return new Promise<boolean>((resolve) => {
    question.value?.finish(false)
    question.value = {
      title,
      message,
      finish(answer) {
        question.value = undefined
        resolve(answer)
      },
    }
  })
}
export const notice = ref<{ message: string; error: boolean }>()
let timeout: number
export function notify(message: string, error = false) {
  clearTimeout(timeout)
  notice.value = { message, error }
  timeout = window.setTimeout(() => (notice.value = undefined), error ? 5000 : 3000)
}
export function validate(event: Event) {
  const form = event.currentTarget as HTMLFormElement
  const invalid = form.querySelector<HTMLInputElement>('input:invalid')
  if (!invalid) return true
  invalid.focus()
  notify(invalid.type === 'url' ? t('请输入有效的图片地址') : t('请检查填写内容'), true)
  return false
}
