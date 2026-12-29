<script setup lang="ts">
import AppSelect from './AppSelect.vue'
import { computed, ref } from 'vue'
import { rooms, furniture } from '../stores/house'
import { t } from '../i18n'
import { additions, type Entry, type Proposal } from '../views/inventoryProposal'

const props = defineProps<{ proposal: Proposal; busy: boolean }>()
const emit = defineEmits<{ confirm: [entries: Entry[]]; cancel: [] }>()
let sequence = 0
function row(entry: Entry) {
  const roomId = rooms.value.find((r) => r.id === entry.roomId)?.id ?? null
  return {
    key: sequence++,
    name: entry.name ?? '',
    quantity: entry.quantity ?? '',
    roomId,
    furnitureId: entry.furnitureId ?? null,
    expiry: entry.expiresOn ?? '',
  }
}
const rows = ref(additions(props.proposal).map(row))
function changeRoom(item: ReturnType<typeof row>, roomId: number | null) {
  item.roomId = roomId
  item.furnitureId = null
}
const places = (roomId: number | null) =>
  furniture.value.filter((f) => f.roomId === roomId || f.roomId == null)
const valid = computed(() =>
  rows.value.every(
    (r) =>
      r.name.trim() &&
      Number.isInteger(r.quantity) &&
      Number(r.quantity) > 0 &&
      Number(r.quantity) <= 2147483647 &&
      rooms.value.some((room) => room.id === r.roomId) &&
      (r.furnitureId == null || places(r.roomId).some((f) => f.id === r.furnitureId)),
  ),
)
const total = computed(() => rows.value.reduce((sum, r) => sum + Number(r.quantity), 0))
function confirm() {
  if (props.busy || !valid.value) return
  emit(
    'confirm',
    rows.value.map((r) => ({
      name: r.name.trim(),
      quantity: Number(r.quantity),
      roomId: r.roomId,
      furnitureId: r.furnitureId,
      expiresOn: r.expiry || null,
    })),
  )
}
</script>
<template>
  <form class="stock" @submit.prevent="confirm">
    <b>{{ t('请确认入库信息') }}</b>
    <small>{{ t('入库条目') }} · {{ rows.length }} / 30　{{ t('合计') }} · {{ total }}</small>
    <section v-for="(r, index) in rows" :key="r.key">
      <header>
        <b>#{{ index + 1 }} · {{ r.name || t('物品名称') }}</b>
        <button
          type="button"
          v-if="rows.length > 1"
          :disabled="busy"
          @click="rows.splice(index, 1)"
        >
          {{ t('移除此项') }}
        </button>
      </header>
      <fieldset @keydown.enter.prevent :disabled="busy">
        <label>
          {{ t('物品名称') }}
          <input v-model="r.name" maxlength="100" required />
        </label>
        <label>
          {{ t('数量') }}
          <input
            v-model.number="r.quantity"
            type="number"
            min="1"
            max="2147483647"
            step="1"
            required
          />
        </label>
        <label>
          {{ t('分区') }}
          <AppSelect
            :model-value="r.roomId"
            required
            :label="t('分区')"
            :disabled="!rooms.length"
            :placeholder="rooms.length ? t('请选择分区') : t('暂无分区')"
            :options="rooms.map((room) => ({ value: room.id, label: room.name + ' #' + room.id }))"
            @update:model-value="changeRoom(r, $event)"
          />
        </label>
        <label>
          {{ t('家具') }}
          <AppSelect
            v-model="r.furnitureId"
            :label="t('家具')"
            :options="[
              { value: null, label: t('不指定家具') },
              ...places(r.roomId).map((f) => ({
                value: f.id,
                label: f.planName + ' · ' + f.name + ' #' + f.id,
              })),
            ]"
          />
        </label>
        <label>
          {{ t('到期日期（选填）') }}
          <input v-model="r.expiry" type="date" max="9999-12-31" />
        </label>
      </fieldset>
    </section>
    <button type="button" :disabled="busy || rows.length >= 30" @click="rows.push(row({}))">
      ＋ {{ t('添加一行') }}
    </button>
    <div class="actions">
      <button type="button" :disabled="busy" @click="emit('cancel')">{{ t('取消') }}</button>
      <button type="submit" class="primary" :disabled="busy || !valid">
        {{ rows.length > 1 ? t('全部确认入库') : t('确认入库') }}
      </button>
    </div>
  </form>
</template>
<style scoped>
.stock {
  max-width: 46rem;
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 4px 18px 18px;
  background: var(--tint);
  container-type: inline-size;
}
section {
  margin: 12px 0;
  padding: 12px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
}
header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--blue);
}
header b {
  overflow-wrap: anywhere;
}
header button {
  flex: none;
  font-size: 12px;
  padding: 5px 8px;
}
small {
  display: block;
  color: var(--muted);
  margin-top: 4px;
}
fieldset {
  border: none;
  padding: 0;
  margin: 10px 0 0;
  min-width: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
label {
  display: grid;
  gap: 5px;
  font-size: 13px;
  min-width: 0;
}
input,
.actions {
  margin-top: 12px;
  flex-wrap: wrap;
  display: flex;
  gap: 8px;
  justify-content: flex-end;
}
@container (max-width:360px) {
  fieldset {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
