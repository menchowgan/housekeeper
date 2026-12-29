<script setup lang="ts">
import { ref, shallowRef } from 'vue'
import { t } from '../i18n'
import {
  exportInventory,
  readInventory,
  type Snapshot,
  type Scope,
  type ImportResult,
} from '../api/inventoryExport'
import { request } from '../api/client'
import { load } from '../stores/house'
import { useSubmit } from '../composables/useSubmit'
import { notify } from '../composables/feedback'
import AppIcon from './AppIcon.vue'
import AppSelect from './AppSelect.vue'
import BaseDialog from './BaseDialog.vue'

const open = ref(false)
const scope = ref<Scope>('all')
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
    const size = await exportInventory(scope.value)
    if (size > 5 * 1024 * 1024) error.value = t('导出的文件超过 5 MB，当前环境无法直接导入。')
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
    snapshot.value = await readInventory(file)
  })
}
function restore() {
  const data = snapshot.value
  if (!data) return
  mode.value = 'import'
  void run(async () => {
    result.value = await request<ImportResult>('/inventory/import', 'POST', data)
    snapshot.value = undefined
    try {
      await load()
    } catch {
      error.value = t('数据已导入，请刷新页面更新列表。')
    }
  })
}
</script>
<template>
  <button type="button" class="transfer" @click="open = true">
    <AppIcon name="download" :size="17" />
    {{ t('导入导出') }}
  </button>
  <BaseDialog v-if="open" :title="t('物品与分区迁移')" @close="close">
    <div class="migration" :aria-busy="busy">
      <section>
        <strong>{{ t('导出 JSON') }}</strong>
        <div class="line">
          <AppSelect
            v-model="scope"
            :label="t('导出范围')"
            :disabled="busy"
            :options="
              [
                { value: 'all', label: t('全部分区和物品') },
                { value: 'items', label: t('物品及关联分区') },
                { value: 'rooms', label: t('仅分区') },
              ] as const
            "
          />
          <button type="button" class="transfer" :disabled="busy" @click="download">
            {{ busy && mode === 'export' ? t('导出中…') : t('导出 JSON') }}
          </button>
        </div>
        <small>{{ t('导出当前账号的数据，不受页面筛选影响。图片只保存地址。') }}</small>
      </section>
      <section>
        <strong>{{ t('导入 JSON') }}</strong>
        <small>
          {{ t('同名分区会复用，完全相同的记录会跳过。不同记录将新增，不会覆盖现有物品。') }}
        </small>
        <small>{{ t('不导入平面图。无法唯一匹配家具时，仅保留物品的分区。') }}</small>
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
            {{ t('物品记录') }}
            <b>{{ snapshot.items.length }}</b>
          </span>
        </div>
        <button
          type="button"
          v-if="snapshot"
          class="primary"
          :disabled="busy || (!snapshot.rooms.length && !snapshot.items.length)"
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
            <span>
              {{ t('新增物品') }}
              <b>{{ result.addedItems }}</b>
            </span>
            <span>
              {{ t('跳过重复记录') }}
              <b>{{ result.skippedItems }}</b>
            </span>
          </div>
          <p v-if="result.unmatchedFurniture">
            {{ t('未绑定家具的新增记录') }} · {{ result.unmatchedFurniture }}
          </p>
        </div>
      </section>
      <p role="alert" v-if="error">{{ error }}</p>
    </div>
  </BaseDialog>
</template>
<style scoped src="./transfer.css"></style>
