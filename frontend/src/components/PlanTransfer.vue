<script setup lang="ts">
import { ref, shallowRef } from 'vue'
import { t } from '../i18n'
import { downloadJson, readJson } from '../api/jsonFile'
import { request } from '../api/client'
interface Snapshot {
  rooms: unknown[]
  plans: unknown[]
}
interface ImportResult {
  planId: number
  addedPlans: number
  skippedPlans: number
  repairedPlans: number
  addedRooms: number
  reusedRooms: number
}
const props = defineProps<{
  current?: number
  disabled: boolean
  refresh: (id: number) => Promise<void>
}>()
type Scope = 'all' | 'current'
import { useSubmit } from '../composables/useSubmit'
import { notify } from '../composables/feedback'
import AppIcon from './AppIcon.vue'
import AppSelect from './AppSelect.vue'
import BaseDialog from './BaseDialog.vue'

const open = ref(false)
const scope = ref<Scope>('current')
const fileInput = ref<HTMLInputElement>()
const fileName = ref('')
const snapshot = shallowRef<Snapshot>()
const result = ref<ImportResult>()
const { busy, run, error } = useSubmit()
const mode = ref<'export' | 'read' | 'import'>()
function close() {
  if (busy.value) return
  open.value = false
  error.value = ''
  snapshot.value = undefined
  result.value = undefined
  fileName.value = ''
}
function download() {
  mode.value = 'export'
  void run(async () => {
    const query = scope.value === 'current' ? '?id=' + props.current : ''
    const data = await request<Snapshot>('/floor-plans/export' + query)
    const size = downloadJson(data, 'floor-plans-' + scope.value)
    if (size > 5 * 1024 * 1024) error.value = t('文件超过 5 MB，请按当前平面图分别导出。')
    else notify(t('已导出 JSON 文件'))
  })
}
function read() {
  const input = fileInput.value
  const file = input?.files?.[0]
  if (!input || !file || busy.value) return
  input.value = ''
  fileName.value = file.name
  result.value = undefined
  snapshot.value = undefined
  mode.value = 'read'
  void run(async () => {
    const data = await readJson(file)
    if (
      data?.format !== 'housekeeper.floor-plans' ||
      data.version !== 1 ||
      !Array.isArray(data.rooms) ||
      !Array.isArray(data.plans) ||
      !data.plans.length
    )
      throw new Error(t('请选择有效的平面图 JSON 文件。'))
    snapshot.value = data
  })
}
function restore() {
  const data = snapshot.value
  if (!data) return
  mode.value = 'import'
  void run(async () => {
    result.value = await request<ImportResult>('/floor-plans/import', 'POST', data)
    snapshot.value = undefined
    try {
      await props.refresh(result.value.planId)
    } catch {
      error.value = t('数据已导入，请刷新页面更新列表。')
    }
  })
}
</script>
<template>
  <button type="button" class="transfer" :disabled="disabled" @click="open = true">
    <AppIcon name="download" :size="17" />
    {{ t('导入导出') }}
  </button>
  <BaseDialog v-if="open" :title="t('平面图迁移')" @close="close">
    <div class="migration" :aria-busy="busy">
      <section v-if="current">
        <strong>{{ t('导出 JSON') }}</strong>
        <div class="line">
          <AppSelect
            v-model="scope"
            :label="t('导出范围')"
            :disabled="busy"
            :options="
              [
                { value: 'current', label: t('当前平面图') },
                { value: 'all', label: t('全部平面图') },
              ] as const
            "
          />
          <button type="button" class="transfer" :disabled="busy" @click="download">
            {{ busy && mode === 'export' ? t('导出中…') : t('导出 JSON') }}
          </button>
        </div>
      </section>
      <section>
        <strong>{{ t('导入 JSON') }}</strong>
        <small>
          {{ t('包含底图、家具和关联分区。迁移时请先导入平面图，再导入物品。') }}
        </small>
        <small>
          {{
            t(
              '复用同名分区，跳过相同平面图。唯一同名且仅缺少分区绑定时会补齐绑定，其他不同布局另存。',
            )
          }}
        </small>
        <input ref="fileInput" hidden type="file" accept=".json,application/json" @change="read" />
        <button type="button" class="choose" :disabled="busy" @click="fileInput?.click()">
          {{ fileName || t('选择 JSON 文件') }}
        </button>
        <div v-if="snapshot" class="counts">
          <span>
            {{ t('房屋分区') }}
            <b>{{ snapshot.rooms.length }}</b>
          </span>
          <span>
            {{ t('房屋平面图') }}
            <b>{{ snapshot.plans.length }}</b>
          </span>
        </div>
        <button
          type="button"
          v-if="snapshot"
          class="primary"
          :disabled="busy || (!snapshot.rooms.length && !snapshot.plans.length)"
          @click="restore"
        >
          {{ busy ? t('正在导入…') : t('一键导入') }}
        </button>
        <div v-if="result" role="status" class="outcome">
          <strong>{{ t('导入完成') }}</strong>
          <div class="counts">
            <span>
              {{ t('新增分区') }}
              <b>{{ result.addedRooms }}</b>
            </span>
            <span>
              {{ t('复用分区') }}
              <b>{{ result.reusedRooms }}</b>
            </span>
            <span v-if="result.repairedPlans">
              {{ t('已修复绑定的平面图') }}
              <b>{{ result.repairedPlans }}</b>
            </span>
            <span>
              {{ t('新增平面图') }}
              <b>{{ result.addedPlans }}</b>
            </span>
            <span>
              {{ t('跳过重复记录') }}
              <b>{{ result.skippedPlans }}</b>
            </span>
          </div>
        </div>
      </section>
      <p role="alert" v-if="error">{{ error }}</p>
    </div>
  </BaseDialog>
</template>
<style scoped src="./transfer.css"></style>
