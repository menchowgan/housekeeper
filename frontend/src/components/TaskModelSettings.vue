<script setup lang="ts">
import MemoryServiceEditor from './MemoryServiceEditor.vue'
import type { MemoryDraft } from '../stores/session'
import { ref, watch } from 'vue'
import { notify } from '../composables/feedback'
import { useSubmit } from '../composables/useSubmit'
import { settings, activeProvider as selected, configure, providerName } from '../stores/session'
import { t } from '../i18n'
const emit = defineEmits<{ saved: [] }>()
const { busy, error, run } = useSubmit()
function defaults() {
  return { summary: '', inventory: '', extraction: '', embedding: '' }
}

function draft(kind?: 'fact' | 'embed'): MemoryDraft {
  const old = kind && selected.value?.services?.[kind]
  return {
    type: old?.type ?? 'default',
    url: old?.url ?? '',
    model: old?.model ?? '',
    key: '',
    clearKey: false,
  }
}
const fact = ref(draft())
const embed = ref(draft())
function reset() {
  tasks.value = defaults()
  fact.value = draft()
  embed.value = draft()
}
const tasks = ref(defaults())
watch(
  selected,
  () => {
    fact.value = draft('fact')
    embed.value = draft('embed')
    tasks.value = { ...defaults(), ...selected.value?.tasks }
    error.value = ''
  },
  { immediate: true },
)
async function save() {
  const { provider, model, context, temperature, rounds } = settings.value!
  await configure({
    provider,
    model,
    context,
    temperature,
    rounds,
    tasks: {
      ...tasks.value,
      extraction: fact.value.type === 'default' ? tasks.value.extraction : '',
      embedding: embed.value.type === 'default' ? tasks.value.embedding : '',
    },
    services: { fact: { ...fact.value }, embed: { ...embed.value } },
  })
  fact.value.key = ''
  embed.value.key = ''
  notify(t('已保存设置'))
  emit('saved')
}
</script>
<template>
  <form v-if="selected" @submit.prevent="run(save)">
    <fieldset class="task-models" :disabled="busy">
      <legend>{{ providerName(selected.id) }} · {{ selected.model }}</legend>
      <p class="muted">{{ t('主模型负责首轮对话和工具选择，以下设置按服务商分别保存。') }}</p>
      <label>
        {{ t('库存查询后处理') }}
        <select v-model="tasks.inventory">
          <option value="">{{ t('跟随主模型') }} · {{ selected.model }}</option>
          <option v-for="m in selected.models" :key="m" :value="m">{{ m }}</option>
        </select>
      </label>
      <label>
        {{ t('上下文总结') }}
        <select v-model="tasks.summary">
          <option value="">{{ t('跟随主模型') }} · {{ selected.model }}</option>
          <option v-for="m in selected.models" :key="m" :value="m">{{ m }}</option>
        </select>
      </label>
      <MemoryServiceEditor
        v-model="fact"
        kind="fact"
        :preset="settings!.localFact"
        :use-provider="!!tasks.extraction"
      >
        <label>
          {{ t('模型名称') }}
          <select v-model="tasks.extraction">
            <option value="">Ollama · {{ settings?.localFact }}</option>
            <option v-for="m in selected.models" :key="m" :value="m">
              {{ providerName(selected.id) }} · {{ m }}
            </option>
          </select>
        </label>
        <p v-if="tasks.extraction" class="notice">
          {{ t('提取记忆时，用户原文会发送给所选服务商，可能额外计费。') }} {{ selected.host }}
        </p>
      </MemoryServiceEditor>
      <MemoryServiceEditor
        v-model="embed"
        kind="embed"
        :preset="tasks.embedding || settings!.defaultEmbedding"
        :use-provider="false"
      >
        <label>
          {{ t('模型名称') }}
          <select v-model="tasks.embedding">
            <option value="">{{ t('部署默认') }} · {{ settings?.defaultEmbedding }}</option>
            <option
              v-for="m in settings?.embeddings.filter((m) => m !== settings?.defaultEmbedding)"
              :key="m"
              :value="m"
            >
              {{ m }}
            </option>
          </select>
        </label>
      </MemoryServiceEditor>
      <p class="muted">
        {{ t('向量模型由服务器提供，切换后按需重建索引。总结和记忆开关位于 AI 助手设置。') }}
      </p>
      <button type="button" @click="reset">{{ t('恢复默认分工') }}</button>
    </fieldset>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="primary" :disabled="busy">{{ busy ? t('加载中') : t('保存设置') }}</button>
  </form>
</template>
<style scoped>
.task-models {
  min-width: 0;
  margin: 6px 0;
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: 14px;
  display: grid;
  gap: 12px;
}
.task-models legend {
  font-weight: 600;
  color: var(--blue);
  padding: 0 5px;
}
.task-models label {
  display: grid;
  gap: 5px;
  min-width: 0;
}
.task-models p {
  font-size: 13px;
  line-height: 1.6;
  margin: 0;
  overflow-wrap: anywhere;
}
.task-models button {
  justify-self: start;
}
.notice {
  background: var(--tint);
  padding: 10px;
  border-radius: 9px;
}

select {
  font: inherit;
  color: inherit;
  background: var(--control-bg);
  padding: 10px;
  width: 100%;
  min-width: 0;
  border: 1px solid var(--outline);
  border-radius: 10px;
}
</style>
