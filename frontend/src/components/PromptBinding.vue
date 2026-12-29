<script setup lang="ts">
import AppSelect from './AppSelect.vue'
import { ref, watch, onMounted, onUnmounted } from 'vue'
import { request } from '../api/client'
import { notify } from '../composables/feedback'
import { t } from '../i18n'
const props = defineProps<{
  provider: string
  session: string
  locked: boolean
  ensure: () => Promise<string>
  run: (task: () => Promise<void>) => Promise<void>
}>()
interface Options {
  defaultId: string
  selected: string
  presets: { id: string; name: string }[]
}
const data = ref<Options>()
const saving = ref(false)
const failed = ref(false)
const url = () => '/assistant/presets/binding?provider=' + encodeURIComponent(props.provider)
let version = 0
async function load() {
  const requestId = ++version
  data.value = undefined
  failed.value = false
  try {
    const options = await request<Options>(url() + '&session=' + encodeURIComponent(props.session))
    if (version === requestId) data.value = options
  } catch {
    if (version === requestId) failed.value = true
  }
}
watch(() => [props.session, props.provider], load, { immediate: true })
onMounted(() => window.addEventListener('hk-prompts-saved', load))
onUnmounted(() => window.removeEventListener('hk-prompts-saved', load))
async function change(id: string) {
  await props.run(async () => {
    saving.value = true
    try {
      const session = props.session || (await props.ensure())
      const ticket = ++version
      const options = await request<Options>(url(), 'PUT', { session, id })
      if (ticket === version) data.value = options
    } catch (e) {
      notify((e as Error).message, true)
    } finally {
      saving.value = false
    }
  })
}
</script>
<template>
  <AppSelect
    v-if="data"
    class="binding"
    :model-value="data.selected"
    :label="t('提示词预设')"
    :disabled="locked || saving"
    @update:model-value="change"
    :options="[
      {
        value: '',
        label: t('跟随默认') + ' · ' + data.presets.find((p) => p.id === data?.defaultId)?.name,
      },
      ...data.presets.map((p) => ({ value: p.id, label: p.name })),
    ]"
  />
  <button v-else-if="failed" type="button" @click="load">{{ t('重试') }}</button>
</template>
<style scoped>
.binding {
  max-width: 150px;
  min-width: 65px;
  width: 25%;
}
.binding :deep(.control) {
  min-height: 36px;
  font-size: 13px;
  padding: 7px;
  color: var(--blue);
  background: var(--tint);
  gap: 4px;
}
</style>
