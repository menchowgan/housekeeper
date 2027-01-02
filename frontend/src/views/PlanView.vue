<script setup lang="ts">
import { manageHome } from '../stores/account'
import { computed, ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { plans, type Shape, type Tool, type Plan, type Summary } from '../api/floorPlan'
import { ask, notify } from '../composables/feedback'
import { geometryError } from '../composables/usePlanDrag'
import { usePlanHistory } from '../composables/usePlanHistory'
import { useSubmit } from '../composables/useSubmit'
import { rooms, load, locationRevision } from '../stores/house'
import { t } from '../i18n'
import AppSelect from '../components/AppSelect.vue'
import BaseDialog from '../components/BaseDialog.vue'
import PlanProperties from '../components/floor-plan/PlanProperties.vue'
import PlanTransfer from '../components/PlanTransfer.vue'
import PageHeader from '../components/PageHeader.vue'
import FurniturePalette from '../components/floor-plan/FurniturePalette.vue'
import { furnitureStyles, type FurnitureStyle } from '../components/floor-plan/furniture'
import FloorPlan from '../components/FloorPlan.vue'
const route = useRoute(),
  router = useRouter()
const { draft, selected, past, future, begin, change, step } = usePlanHistory()
const { busy, error, run } = useSubmit()
const list = ref<Summary[]>([]),
  current = ref<Plan>(),
  tool = ref<Tool>('SELECT')
const snap = ref(false),
  wide = ref(false),
  binding = ref<number | null>(null)
const form = ref<{ id: number; name: string; description: string }>()
const shape = computed(() => draft.value?.elements[selected.value])
const preset = ref<FurnitureStyle | null>('SOFA')
function chooseStyle(value: FurnitureStyle | null) {
  preset.value = value
  const s = shape.value
  if (s?.elementType !== 'FURNITURE' || (s.furnitureStyle ?? null) === value) return
  const old = s.furnitureStyle && furnitureStyles[s.furnitureStyle]
  const next = value && furnitureStyles[value]
  const customName = s.label?.trim() && (!old || s.label !== t(old.name))
  patch({
    furnitureStyle: value,
    quarterTurns: 0,
    fillColor: next?.color ?? s.fillColor,
    label: customName ? s.label : next ? t(next.name) : s.label,
  })
}
const canvas = ref<InstanceType<typeof FloorPlan>>()
const tools = computed(() => ({
  SELECT: t('选择'),
  PERIMETER: t('一笔围墙'),
  ROOM: t('房间'),
  POLYGON: t('多边形'),
  CORRIDOR: t('走廊'),
  DOOR: t('门'),
  WINDOW: t('窗'),
  FURNITURE: t('家具'),
  WALL: t('墙体'),
  TEXT: t('文字'),
}))
function chooseTool(key: Tool) {
  tool.value = key
  selected.value = -1
}
watch(tool, () => {
  if (tool.value !== 'SELECT') selected.value = -1
})
watch(error, (e) => {
  if (e) notify(e, true)
})
async function refreshImported(id: number) {
  await load()
  list.value = await plans.list()
  current.value = await plans.get(id)
}
async function reload() {
  const rows = await plans.list()
  const target =
    rows.find((r) => r.id === Number(route.query.plan)) ?? rows.find((r) => r.isDefault) ?? rows[0]
  list.value = rows
  current.value = target ? await plans.get(target.id) : undefined
}
const markers = computed(() => {
  if (!current.value || draft.value || Number(route.query.plan) !== current.value.id) return []
  const { room, furniture } = route.query
  return current.value.elements.flatMap((s, i) =>
    (furniture ? s.furnitureId === Number(furniture) : s.roomId === Number(room)) ? [i] : [],
  )
})
watch(current, (plan) => {
  if (plan && Number(route.query.plan) === plan.id && (route.query.room || route.query.furniture)) {
    if (!markers.value.length) notify(t('平面图已变更，未找到原位置。'), true)
    return
  }
  if (route.name === 'plan')
    void router.replace({
      path: '/plan',
      query: plan && !plan.isDefault ? { plan: String(plan.id) } : {},
    })
})
onMounted(() => run(reload))
watch(locationRevision, () => {
  if (!draft.value && !busy.value && !form.value) void run(reload)
})
function select(id: number) {
  run(async () => {
    current.value = await plans.get(id)
  })
}
function metadata(plan?: Plan) {
  error.value = ''
  form.value = { id: plan?.id ?? 0, name: plan?.name ?? '', description: plan?.description ?? '' }
}
function edit() {
  begin(current.value)
  tool.value = current.value?.elements.length ? 'SELECT' : 'PERIMETER'
  binding.value =
    rooms.value.find((r) => !current.value?.elements.some((e) => e.roomId === r.id))?.id ?? null
}
function saveMeta() {
  const input = form.value
  if (!input?.name) return
  run(async () => {
    const plan = input.id
      ? await plans.update({ ...current.value!, ...input })
      : await plans.create(input.name, input.description)
    current.value = plan
    form.value = undefined
    list.value = await plans.list()
    if (!input.id) edit()
    else await load()
  })
}
function makeDefault() {
  run(async () => {
    current.value = await plans.update({ ...current.value!, isDefault: true })
    list.value = await plans.list()
    notify(t('已设为默认'))
  })
}
async function removePlan() {
  const plan = current.value
  if (!plan || !(await ask(t('删除平面图'), plan.name + ' · ' + t('分区和物品将保留')))) return
  run(async () => {
    await plans.remove(plan)
    await load()
    await reload()
    notify(t('平面图已删除'))
  })
}
function save() {
  if (canvas.value?.drawing && !canvas.value.finishWall()) return
  const data = draft.value
  if (!data) return
  run(async () => {
    current.value = await plans.save(data)
    begin()
    await load()
    notify(t('布局已更新'))
  })
}
function place(index: number, s: Shape) {
  const elements = draft.value!.elements.slice()
  if (index < 0) index = elements.length
  elements[index] = s
  change({ elements })
  selected.value = index
  tool.value = 'SELECT'
  if (s.roomId)
    binding.value = rooms.value.find((r) => !elements.some((e) => e.roomId === r.id))?.id ?? null
}
function patch(data: Partial<Shape>) {
  if (shape.value) place(selected.value, { ...shape.value, ...data })
}
function rotate() {
  const s = shape.value,
    plan = draft.value
  if (!s || !plan) return
  const next = {
    ...s,
    quarterTurns: s.furnitureStyle ? ((s.quarterTurns ?? 0) + 1) % 4 : undefined,
    width: s.height,
    height: s.width,
    points:
      s.points
        ?.split(' ')
        .map((pair) => {
          const [x, y] = pair.split(',').map(Number)
          return 1000 - y + ',' + x
        })
        .join(' ') ?? null,
  }
  next.x = Math.max(0, Math.min(next.x, plan.canvasWidth - next.width))
  next.y = Math.max(0, Math.min(next.y, plan.canvasHeight - next.height))
  if (next.width > plan.canvasWidth || next.height > plan.canvasHeight)
    return notify(t('请检查分区、图形边界及重叠'), true)
  const error = geometryError(plan, next, selected.value)
  if (error) return notify(error, true)
  place(selected.value, next)
}
function remove() {
  change({ elements: draft.value!.elements.filter((_, i) => i !== selected.value) })
  selected.value = -1
}
async function clear() {
  if (await ask(t('清空画布'), t('清空当前布局？分区和物品会保留。'))) {
    change({ elements: [], backgroundImage: null })
    selected.value = -1
    tool.value = 'SELECT'
  }
}
function keyboard(e: KeyboardEvent) {
  if (
    canvas.value?.drawing &&
    !document.querySelector('.modal-layer') &&
    !(e.target instanceof HTMLInputElement)
  ) {
    if (e.key === 'Escape') canvas.value.cancelWall()
    else if (e.key === 'Enter' && !(e.target instanceof HTMLButtonElement))
      canvas.value.finishWall()
    else if (e.key === 'Backspace' || ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'z'))
      canvas.value.undoWall()
    else return
    e.preventDefault()
    return
  }
  if (e.key === 'Escape' && !document.querySelector('.modal-layer')) wide.value = false
  if (
    !draft.value ||
    busy.value ||
    document.querySelector('.modal-layer') ||
    e.target instanceof HTMLInputElement
  )
    return
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'z') {
    e.preventDefault()
    step(e.shiftKey ? 1 : -1)
  }
}
onMounted(() => window.addEventListener('keydown', keyboard))
onBeforeUnmount(() => window.removeEventListener('keydown', keyboard))
onBeforeRouteLeave(
  () =>
    !busy.value &&
    ((!past.value && !canvas.value?.drawing) || ask(t('放弃修改'), t('布局尚未保存'))),
)
</script>
<template>
  <PageHeader :subtitle="t('点击房间或已命名的家具查看物品')">
    <div v-if="manageHome" style="display: flex; gap: 10px; flex-wrap: wrap">
      <PlanTransfer :current="current?.id" :disabled="busy || !!draft" :refresh="refreshImported" />
      <button class="primary" :disabled="busy || !!draft" @click="metadata()">
        {{ t('新建平面图') }}
      </button>
    </div>
  </PageHeader>
  <section class="card section plan-page" :class="{ wide }" :aria-busy="busy">
    <div class="filters" v-if="current && !draft">
      <AppSelect
        :label="t('房屋平面图')"
        :model-value="current.id"
        :options="list.map((p) => ({ value: p.id, label: (p.isDefault ? '★ ' : '') + p.name }))"
        @update:model-value="select"
      />
      <button v-if="manageHome" @click="metadata(current)">{{ t('编辑') }}</button>
      <button v-if="manageHome && !current.isDefault" @click="makeDefault">{{ t('设为默认') }}</button>
      <button class="danger" v-if="manageHome" @click="removePlan">{{ t('删除平面图') }}</button>
      <button class="push" @click="wide = !wide">{{ wide ? t('退出全屏') : t('全屏') }}</button>
      <button class="primary" v-if="manageHome" @click="edit">{{ t('编辑布局') }}</button>
    </div>
    <p v-if="current?.description && !draft" class="muted description">{{ current.description }}</p>
    <template v-if="draft">
      <div class="filters">
        <strong>{{ draft.name }}</strong>
        <button
          :disabled="!past && !canvas?.drawing"
          @click="canvas?.drawing ? canvas.undoWall() : step(-1)"
        >
          {{ t('撤销') }}
        </button>
        <button :disabled="!future || canvas?.drawing" @click="step(1)">{{ t('重做') }}</button>
        <button :class="{ active: snap }" :aria-pressed="snap" @click="snap = !snap">
          {{ t('网格吸附') }}
        </button>
        <button @click="wide = !wide">{{ wide ? t('退出全屏') : t('全屏') }}</button>
        <button class="push" @click="begin()">{{ t('取消编辑') }}</button>
        <button class="primary" @click="save">{{ t('保存布局') }}</button>
      </div>
      <div class="filters toolset">
        <button
          v-for="(text, key) in tools"
          :key="key"
          :class="{ active: tool === key }"
          :aria-pressed="tool === key"
          @click="chooseTool(key)"
        >
          {{ text }}
        </button>
        <button :disabled="!shape" @click="rotate">{{ t('旋转') }} 90°</button>
        <button class="danger" :disabled="!shape" @click="remove">{{ t('移除所选') }}</button>
        <button class="danger" @click="clear">{{ t('清空画布') }}</button>
      </div>
    </template>
    <p v-if="error" class="danger">
      {{ error }}
      <button v-if="!draft" @click="run(reload)">{{ t('重试') }}</button>
    </p>
    <FloorPlan
      ref="canvas"
      v-if="current"
      :key="current.id"
      :plan="draft ?? current"
      :markers="markers"
      :tool="draft ? tool : undefined"
      :preset="preset"
      :selected="draft ? selected : undefined"
      :binding="binding"
      :snap="snap"
      @select="selected = $event"
      @place="place"
    />
    <div v-else-if="!busy && !error" class="empty-plan">
      <h2>{{ t('请先创建分区并绘制布局') }}</h2>
      <RouterLink to="/rooms">{{ t('房屋分区') }}</RouterLink>
    </div>
    <template v-if="draft">
      <FurniturePalette
        v-if="tool === 'FURNITURE' || shape?.elementType === 'FURNITURE'"
        :value="shape ? (shape.furnitureStyle ?? null) : preset"
        :editing="!!shape"
        @choose="chooseStyle"
      />
      <PlanProperties
        :shape="shape"
        :plan="draft"
        :room-tool="tool === 'ROOM' || tool === 'POLYGON'"
        :binding="binding"
        @bind="binding = $event"
        @patch="patch"
        @background="change"
      />
    </template>
  </section>
  <BaseDialog
    v-if="form"
    :title="form.id ? t('编辑布局') : t('新建平面图')"
    @close="form = undefined"
  >
    <form novalidate @submit.prevent="saveMeta">
      <label>
        {{ t('平面图名称') }}
        <input v-model.trim="form.name" maxlength="100" :placeholder="t('我的家')" />
      </label>
      <label>
        {{ t('描述') }}
        <input v-model.trim="form.description" maxlength="500" />
      </label>
      <button class="primary" :disabled="!form.name || busy">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
