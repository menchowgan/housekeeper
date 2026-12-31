<script setup lang="ts">
import { computed, ref } from 'vue'
import { t, quantity } from '../i18n'
import { assignedName, deleteBatch, type Item, type Room } from '../stores/house'
import { ask, notify } from '../composables/feedback'
import { useSubmit } from '../composables/useSubmit'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ kind: 'items' | 'rooms'; rows: Room[] }>()
const open = ref(false)
const chosen = ref(new Set<number>())
const { busy, run, error } = useSubmit()
const title = computed(() => (props.kind === 'rooms' ? t('批量删除分区') : t('批量删除物品')))
const selected = computed(() => props.rows.filter((row) => chosen.value.has(row.id)))
const all = computed(() => selected.value.length === props.rows.length)
function show() {
  chosen.value.clear()
  error.value = ''
  open.value = true
}
function detail(row: Room) {
  if (!('quantity' in row)) return row.description
  const item = row as Item
  return [assignedName(item.roomId), item.furnitureName, quantity(item.quantity), item.expiresOn]
    .filter(Boolean)
    .join(' · ')
}
function remove() {
  void run(async () => {
    const rows = selected.value
    if (!rows.length) return
    const names =
      rows
        .slice(0, 5)
        .map((r) => r.name)
        .join('、') + (rows.length > 5 ? '…' : '')
    const warning =
      props.kind === 'rooms'
        ? t('删除分区？物品将保留并变为未分区。')
        : t('将删除所选物品的全部数量，此操作无法撤销。')
    if (!(await ask(title.value + ' (' + rows.length + ')', names + ' · ' + warning))) return
    await deleteBatch(
      props.kind,
      rows.map((row) => row.id),
    )
    open.value = false
    notify((props.kind === 'rooms' ? t('分区已删除') : t('物品已删除')) + ' · ' + rows.length)
  })
}
</script>
<template>
  <button type="button" class="batch" :disabled="!rows.length" @click="show">
    {{ t('批量删除') }}
  </button>
  <BaseDialog v-if="open" :title="title" @close="!busy && (open = false)">
    <div class="between bar">
      <label>
        <input
          type="checkbox"
          :disabled="busy"
          :checked="all"
          :indeterminate="!!selected.length && !all"
          @change="chosen = all ? new Set() : new Set(rows.map((r) => r.id))"
        />
        {{ t(kind === 'items' ? '全选本页' : '全选当前列表') }}
      </label>
      <span>{{ selected.length }} / {{ rows.length }}</span>
    </div>
    <div class="choices">
      <label v-for="row in rows" :key="row.id" :class="{ picked: chosen.has(row.id) }">
        <input v-model="chosen" type="checkbox" :value="row.id" :disabled="busy" />
        <span>
          {{ row.name }}
          <small>{{ detail(row) }}</small>
        </span>
      </label>
    </div>
    <p role="alert" class="danger" v-if="error || selected.length > 10000">
      {{ error || t('单次最多删除 10000 条记录。') }}
    </p>
    <div class="buttons">
      <button :disabled="busy" @click="open = false">{{ t('取消') }}</button>
      <button
        class="remove"
        :disabled="busy || !selected.length || selected.length > 10000"
        @click="remove"
      >
        {{ t('确认删除') }} ({{ selected.length }})
      </button>
    </div>
  </BaseDialog>
</template>
<style scoped>
.batch {
  color: var(--danger, #c94343);
  border: 1px solid var(--outline);
  background: var(--surface);
}
.bar {
  margin: 16px 0 8px;
  color: var(--blue);
}
.choices {
  max-height: 45vh;
  overflow: auto;
  border: 1px solid var(--line);
  border-radius: 12px;
}
label {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  cursor: pointer;
  overflow-wrap: anywhere;
}
input[type='checkbox'] {
  width: 18px;
  height: 18px;
  flex: none;
  accent-color: var(--blue);
  appearance: auto;
  margin: 0;
}
label + label {
  border-top: 1px solid var(--line);
}
.picked,
label:hover {
  background: var(--tint);
}
small {
  display: block;
  color: var(--muted);
  margin-top: 4px;
}
.buttons {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 18px;
}
.remove {
  background: #bd3737;
  color: white;
}
</style>
