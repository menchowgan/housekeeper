<script setup lang="ts">
import { ref } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
import type { Account } from '../stores/account'
import { ask } from '../composables/feedback'

const props = defineProps<{ user: Account; delegated?: boolean }>()
const code = ref('')
const { busy, error, run } = useSubmit()
async function issue() {
  if (props.delegated && !(await ask(t('生成找回码'), props.user.username + ' · ' + t('请先核实本人身份，仅私下交给本人')))) return
  await run(async () => {
    const result = await request<{ code: string }>('/auth/recovery-code/' + props.user.id, 'POST', {})
    code.value = result.code
  })
}
</script>
<template>
  <div>
    <button v-if="!code" type="button" :disabled="busy" @click="issue">{{ t('生成找回码') }}</button>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="code">
      <label>{{ t('一次性找回码，15 分钟内有效') }}
        <input readonly :value="code" @focus="($event.target as HTMLInputElement).select()" />
      </label>
      <button type="button" @click="code = ''">{{ t('关闭') }}</button>
    </template>
  </div>
</template>
