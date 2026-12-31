<script setup lang="ts">
import { computed, ref, useId } from 'vue'
import FloorPattern from './FloorPattern.vue'
import { finishes } from '../../api/floorPlan'
const preview = useId()
import { t } from '../../i18n'
import { rooms, colors } from '../../stores/house'
import { defaultCanvas, type Shape, type Plan } from '../../api/floorPlan'
import { notify } from '../../composables/feedback'
import AppSelect from '../AppSelect.vue'
const props = defineProps<{
  shape?: Shape
  plan: Plan
  binding: number | null
  roomTool: boolean
}>()
const emit = defineEmits<{
  patch: [s: Partial<Shape>]
  background: [p: Partial<Plan>]
  bind: [id: number | null]
}>()
const palette = [
  '#40546b',
  '#2c3845',
  '#6e827e',
  '#a38668',
  ...colors,
  '#f8fafd',
  '#f3eee4',
  '#bcdedb',
  '#ffcfb8',
]
const file = ref<HTMLInputElement>()
const options = computed(() => [
  { value: null, label: t('未绑定') },
  ...rooms.value.map((r) => ({ value: r.id, label: r.name })),
])
async function upload() {
  const f = file.value?.files?.[0]
  if (!f) return
  file.value!.value = ''
  try {
    if (f.size > 12 * 1024 * 1024 || !['image/jpeg', 'image/png', 'image/webp'].includes(f.type))
      throw Error()
    const planId = props.plan.id
    const img = await createImageBitmap(f)
    const canvas = document.createElement('canvas')
    const scale = Math.min(1, 1600 / Math.max(img.width, img.height))
    canvas.width = Math.round(img.width * scale)
    canvas.height = Math.round(img.height * scale)
    const ctx = canvas.getContext('2d')!
    ctx.fillStyle = 'white'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
    img.close()
    const data = canvas.toDataURL('image/jpeg', 0.8)
    if (data.length > 1500000) throw Error()
    if (props.plan.id === planId) emit('background', { backgroundImage: data })
  } catch {
    notify(t('请使用较小的 JPG、PNG 或 WebP 图片'), true)
  }
}
</script>
<template>
  <div class="properties">
    <template v-if="roomTool || shape?.elementType === 'ROOM'">
      <span>{{ t('绑定分区') }}</span>
      <AppSelect
        :label="t('绑定分区')"
        :model-value="shape ? shape.roomId : binding"
        :options="options"
        @update:model-value="shape ? emit('patch', { roomId: $event }) : emit('bind', $event)"
      />
      <RouterLink v-if="!rooms.length" to="/rooms">{{ t('新增分区') }}</RouterLink>
    </template>
    <input
      v-if="shape && !shape.roomId && shape.elementType !== 'WALL'"
      :value="shape.label"
      :placeholder="shape.elementType === 'FURNITURE' ? t('家具名称') : t('文字')"
      :aria-label="shape.elementType === 'FURNITURE' ? t('家具名称') : t('文字')"
      maxlength="100"
      @input="emit('patch', { label: ($event.target as HTMLInputElement).value })"
    />
    <small v-if="shape?.elementType === 'FURNITURE'">
      {{ t('命名并保存布局后，点击家具管理物品') }}
    </small>
    <template v-if="shape || !roomTool">
      <span>
        {{ shape?.elementType === 'WALL' ? t('墙体颜色') : shape ? t('填充颜色') : t('画布颜色') }}
      </span>
      <div class="swatches">
        <button
          v-if="!shape"
          class="transparent-swatch"
          :aria-label="t('透明')"
          :aria-pressed="plan.backgroundColor.toLowerCase() === defaultCanvas"
          @click="emit('background', { backgroundColor: defaultCanvas })"
        />
        <button
          v-for="color in shape ? palette : palette.filter((c) => c !== defaultCanvas)"
          :key="color"
          :style="{ background: color }"
          :aria-label="color"
          :aria-pressed="(shape?.fillColor ?? plan.backgroundColor).toLowerCase() === color"
          @click="
            shape
              ? emit('patch', { fillColor: color })
              : emit('background', { backgroundColor: color })
          "
        />
      </div>
    </template>
    <div
      v-if="shape?.elementType === 'ROOM'"
      class="finishes"
      role="group"
      :aria-label="t('地板材质')"
    >
      <span>{{ t('地板材质') }}</span>
      <button
        type="button"
        :aria-pressed="!shape.floorMaterial"
        @click="emit('patch', { floorMaterial: null })"
      >
        <svg viewBox="0 0 96 48"><rect width="96" height="48" :fill="shape.fillColor" /></svg>
        {{ t('纯色') }}
      </button>
      <button
        v-for="(label, key) in finishes"
        :key="key"
        type="button"
        :aria-pressed="shape.floorMaterial === key"
        @click="emit('patch', { floorMaterial: key })"
      >
        <svg viewBox="0 0 96 48" preserveAspectRatio="xMidYMid slice">
          <defs><FloorPattern :id="preview + key" :material="key" :tint="shape.fillColor" /></defs>
          <rect width="96" height="48" :fill="'url(#' + preview + key + ')'" />
        </svg>
        {{ t(label) }}
      </button>
    </div>
    <template v-if="!shape">
      <input
        ref="file"
        type="file"
        hidden
        accept="image/jpeg,image/png,image/webp"
        @change="upload"
      />
      <button class="link" @click="file?.click()">{{ t('导入户型底图') }}</button>
      <button
        v-if="plan.backgroundImage"
        class="danger"
        @click="emit('background', { backgroundImage: null })"
      >
        {{ t('移除底图') }}
      </button>
    </template>
  </div>
</template>
<style scoped>
.finishes {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex-basis: 100%;
}
.finishes button {
  display: grid;
  gap: 3px;
  padding: 4px;
  width: 92px;
  height: auto;
  font-size: 12px;
  background: var(--surface);
  border: 1px solid var(--line);
  color: inherit;
}
.finishes svg {
  width: 100%;
  height: 34px;
  border-radius: 6px;
}
.finishes button[aria-pressed='true'] {
  border-color: var(--blue);
  box-shadow: 0 0 0 1px var(--blue);
  color: var(--blue);
}
@media (max-width: 760px) {
  .finishes {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .finishes span {
    grid-column: 1/-1;
  }
  .finishes button {
    width: 100%;
  }
}
.properties,
.swatches {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.properties {
  margin: 12px 0;
  padding: 12px;
  background: var(--tint);
  border-radius: 12px;
}
.swatches {
  gap: 6px;
}
.swatches button {
  border-radius: 50%;
  padding: 0;
  width: 23px;
  height: 23px;
  border: 1px solid #62749855;
}
.swatches button[aria-pressed='true'] {
  outline: 2px solid var(--blue);
  outline-offset: 1px;
}
.transparent-swatch {
  background: repeating-conic-gradient(#bbc5d4 0 25%, white 0 50%) 0 0/10px 10px;
}
</style>
