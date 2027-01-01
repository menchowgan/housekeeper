<script setup lang="ts">
import { computed, ref, onBeforeUnmount } from 'vue'
import { request } from '../api/client'
import { notify } from '../composables/feedback'
import { canUseAI, editStock, familyId, account } from '../stores/account'
import { furniture, rooms, assignedName, refreshStock } from '../stores/house'
import { t, locale } from '../i18n'
import PhotoSource from './PhotoSource.vue'
import AppIcon from './AppIcon.vue'
import AppSelect from './AppSelect.vue'
import BaseDialog from './BaseDialog.vue'
import DatePicker from './DatePicker.vue'
import NumberField from './NumberField.vue'

const props = defineProps<{ room?: number | null; place?: number | null }>()
type Model = {
  provider: string
  model: string
  host: string
  ready: boolean
  supported: boolean
  revision: number
}
type Draft = { name: string; quantity: number; expiresOn: string | null }
type Row = Draft & { key: number; target: string }
const open = ref(false),
  busy = ref(false),
  saving = ref(false),
  error = ref('')
const model = ref<Model>(),
  mode = ref<'RECEIPT' | 'OBJECTS'>('OBJECTS')
const acquiring = ref(false),
  image = ref('')
const target = ref(''),
  rows = ref<Row[]>([]),
  review = ref(false)
let sequence = 0,
  generation = 0,
  home: string | undefined,
  owner: number | undefined
let controller: AbortController | undefined
const destinations = computed(() => [
  { value: '', label: t('选择分区或家具') },
  ...rooms.value.map((r) => ({ value: 'r' + r.id, label: r.name })),
  ...furniture.value.map((f) => ({
    value: 'f' + f.id,
    label: [assignedName(f.roomId), f.name, f.planName, '#' + f.id].filter(Boolean).join(' / '),
  })),
])
function location(value: string) {
  const id = Number(value.slice(1))
  if (value.startsWith('r') && rooms.value.some((r) => r.id === id))
    return { roomId: id, furnitureId: null }
  const f = furniture.value.find((f) => f.id === id)
  if (value.startsWith('f') && f) return { roomId: f.roomId, furnitureId: f.id }
  return null
}
function checkHome() {
  if (!canUseAI.value || !editStock.value || familyId.value !== home || account.value?.id !== owner)
    throw new Error(t('家庭信息已变化，请刷新'))
}
async function run(task: () => Promise<void>) {
  if (busy.value) return
  const token = ++generation
  busy.value = true
  error.value = ''
  try {
    checkHome()
    await task()
  } catch (e) {
    if (token === generation)
      error.value = e instanceof Error ? e.message : t('无法连接服务，请重试')
  } finally {
    if (token === generation) busy.value = false
  }
}
import { operationId, stockPost } from '../api/client'
let batchKey = ''
function start() {
  batchKey = operationId()
  home = familyId.value
  owner = account.value?.id
  open.value = true
  target.value = props.place ? 'f' + props.place : props.room ? 'r' + props.room : ''
  controller = new AbortController()
  const signal = controller.signal
  run(async () => {
    const data = await request<Model>('/assistant/settings/vision')
    if (!signal.aborted) model.value = data
  })
}
function close() {
  if (saving.value) return
  controller?.abort()
  generation++
  busy.value = false
  open.value = false
  image.value = ''
  model.value = undefined
  rows.value = []
  review.value = false
}
onBeforeUnmount(() => controller?.abort())
function add(draft: Draft = { name: '', quantity: 1, expiresOn: null }) {
  rows.value.push({ ...draft, key: ++sequence, target: target.value })
}
function scan() {
  if (acquiring.value || !image.value || !model.value?.ready) return
  const signal = controller!.signal
  const { provider, model: name } = model.value
  run(async () => {
    const drafts = await request<Draft[]>(
      '/assistant/scan',
      'POST',
      {
        provider,
        model: name,
        revision: model.value!.revision,
        language: locale.value,
        mode: mode.value,
        image: image.value.split(',')[1],
      },
      owner,
      undefined,
      signal,
    )
    if (signal.aborted) return
    checkHome()
    if (!drafts.length) throw new Error(t('没有识别到物品，请换张清晰的照片'))
    rows.value = []
    drafts.forEach(add)
    review.value = true
  })
}
const valid = computed(
  () =>
    rows.value.length > 0 &&
    rows.value.every(
      (r) =>
        r.name.trim() &&
        Number.isInteger(r.quantity) &&
        r.quantity > 0 &&
        r.quantity <= 2147483647 &&
        location(r.target),
    ),
)
function confirm() {
  if (!valid.value || saving.value) return
  run(async () => {
    saving.value = true
    try {
      const items = rows.value.map((r) => ({
        name: r.name.trim(),
        quantity: r.quantity,
        expiresOn: r.expiresOn,
        ...location(r.target),
      }))
      await stockPost('/items/batch', { items }, batchKey, owner)
    } finally {
      saving.value = false
    }
    close()
    notify(t('已入库'))
    await refreshStock()
  })
}
</script>
<template>
  <button type="button" v-if="canUseAI && editStock" class="scan-trigger" @click="start">
    <AppIcon name="camera" :size="18" />
    {{ t('拍照入库') }}
  </button>
  <BaseDialog v-if="open" wide :title="review ? t('请确认入库信息') : t('拍照入库')" @close="close">
    <div class="scan" :aria-busy="busy">
      <template v-if="!review">
        <div class="modes">
          <button
            :disabled="busy"
            type="button"
            :aria-pressed="mode === 'OBJECTS'"
            @click="mode = 'OBJECTS'"
          >
            {{ t('物品照片') }}
          </button>
          <button
            :disabled="busy"
            type="button"
            :aria-pressed="mode === 'RECEIPT'"
            @click="mode = 'RECEIPT'"
          >
            {{ t('购物小票') }}
          </button>
        </div>
        <PhotoSource v-model="image" v-model:active="acquiring" :disabled="busy" />
        <small>
          {{
            mode === 'RECEIPT'
              ? t('拍全商品名和数量，请遮挡支付信息。')
              : t('让物品清晰入镜，尽量避免遮挡。')
          }}
          {{ t('每次最多识别 30 项。') }}
        </small>
        <p v-if="model" class="notice">
          {{ t('点击开始识别后，图片将发送至以下识别模型。') }}
          <br />
          <b>{{ model.model }} · {{ model.host }}</b>
        </p>
        <p v-if="model && !model.ready" class="danger">
          {{
            model.supported
              ? t('请先在模型设置中填写 API Key')
              : t('当前模型不支持图片，请改用视觉模型')
          }}
          <RouterLink to="/settings/tasks" @click="close">{{ t('拍照与小票识别') }}</RouterLink>
        </p>
      </template>
      <template v-else>
        <details>
          <summary>{{ t('图片预览') }}</summary>
          <img :src="image" :alt="t('图片预览')" />
        </details>
        <small>{{ t('请核对品名、数量和到期日，移除不需要的物品。') }}</small>
      </template>
      <div class="destination">
        <strong>{{ t('默认存放位置') }}</strong>
        <AppSelect
          v-model="target"
          :label="t('默认存放位置')"
          :disabled="busy"
          :options="destinations"
        />
        <button
          v-if="review"
          type="button"
          :disabled="busy || !target"
          @click="rows.forEach((row) => (row.target = target))"
        >
          {{ t('应用到全部') }}
        </button>
      </div>
      <template v-if="review">
        <fieldset v-for="(row, i) in rows" :key="row.key" :disabled="busy">
          <div class="row-title">
            <b>#{{ i + 1 }}</b>
            <button class="link danger" type="button" @click="rows.splice(i, 1)">
              {{ t('移除此项') }}
            </button>
          </div>
          <div class="fields">
            <label>
              {{ t('物品名称') }}
              <input v-model="row.name" required maxlength="100" />
            </label>
            <div>
              {{ t('数量') }}
              <NumberField v-model="row.quantity" :min="1" :label="t('数量')" />
            </div>
            <div>
              {{ t('存放位置') }}
              <AppSelect v-model="row.target" :options="destinations" :label="t('存放位置')" />
            </div>
            <div>
              {{ t('到期日期') }}
              <DatePicker v-model="row.expiresOn" />
            </div>
          </div>
        </fieldset>
        <button type="button" :disabled="busy || rows.length >= 30" @click="add()">
          + {{ t('补充物品') }}
        </button>
        <p v-if="rows.some((r) => !location(r.target))" class="muted">
          {{ t('请为每件物品选择分区或家具') }}
        </p>
      </template>
      <p v-if="error" role="alert" class="danger">{{ error }}</p>
      <div class="controls bottom">
        <button type="button" :disabled="saving" @click="close">{{ t('取消') }}</button>
        <button
          v-if="review"
          type="button"
          class="primary"
          :disabled="busy || !valid"
          @click="confirm"
        >
          {{ t('全部确认入库') }} ({{ rows.length }})
        </button>
        <button
          v-else
          type="button"
          class="primary"
          :disabled="busy || acquiring || !model?.ready || !image"
          @click="scan"
        >
          {{ busy ? t('加载中') : t('开始识别') }}
        </button>
      </div>
    </div>
  </BaseDialog>
</template>
<style scoped>
.scan-trigger,
.modes button[aria-pressed='true'] {
  background: var(--tint);
  color: var(--blue);
}
.scan,
fieldset,
.destination {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.scan {
  margin-top: 14px;
  container-type: inline-size;
  overflow-wrap: anywhere;
}
.modes,
.fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
fieldset,
.notice {
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 14px;
  margin: 0;
}
.scan img {
  max-width: 100%;
  max-height: 34vh;
  object-fit: contain;
}
details img {
  max-height: none;
}
summary {
  cursor: pointer;
  color: var(--blue);
}
.controls,
.row-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: space-between;
}
.bottom {
  justify-content: flex-end;
}
.destination {
  align-items: center;
  grid-template-columns: auto minmax(0, 1fr) auto;
  gap: 8px;
}
.fields > * {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.fields input {
  min-width: 0;
  width: 100%;
}
small,
.notice {
  color: var(--muted);
  line-height: 1.6;
}
@container (max-width:510px) {
  .fields,
  .destination {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
