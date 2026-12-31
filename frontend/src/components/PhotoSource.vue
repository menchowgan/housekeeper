<script setup lang="ts">
import { onBeforeUnmount, onMounted, nextTick, ref } from 'vue'
import { t } from '../i18n'
import AppSelect from './AppSelect.vue'
import AppIcon from './AppIcon.vue'
import PhotoReceiver from './PhotoReceiver.vue'

const props = defineProps<{ disabled: boolean; mobileOnly?: boolean }>()
const image = defineModel<string>({ required: true })
const active = defineModel<boolean>('active', { required: true })
const mobile =
  /Android|iPhone|iPad|iPod/i.test(navigator.userAgent) ||
  (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
const camera = ref<HTMLInputElement>(),
  files = ref<HTMLInputElement>(),
  video = ref<HTMLVideoElement>()
const capture = ref(false),
  ready = ref(false),
  pairing = ref(false),
  dragging = ref(false),
  error = ref('')
const devices = ref<{ value: string; label: string }[]>([]),
  selected = ref('')
let stream: MediaStream | undefined,
  revision = 0
function stop() {
  revision++
  stream?.getTracks().forEach((track) => track.stop())
  stream = undefined
  if (video.value) video.value.srcObject = null
  ready.value = false
  capture.value = false
  pairing.value = false
  active.value = false
}
function encode(source: CanvasImageSource, width: number, height: number) {
  const scale = Math.min(1, 2048 / Math.max(width, height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(width * scale))
  canvas.height = Math.max(1, Math.round(height * scale))
  const ctx = canvas.getContext('2d')
  if (ctx) {
    ctx.fillStyle = '#fff'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(source, 0, 0, canvas.width, canvas.height)
    for (const quality of [0.9, 0.78, 0.62]) {
      const data = canvas.toDataURL('image/jpeg', quality)
      if (data.startsWith('data:image/jpeg;base64,') && data.length <= 2800000) return data
    }
  }
  throw new Error()
}
async function webcam(id = '') {
  stop()
  error.value = ''
  if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
    error.value = t('摄像头需要 HTTPS 或 localhost，也可选择本地图片')
    return
  }
  const version = revision
  capture.value = active.value = true
  try {
    const s = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: {
        width: { ideal: 1920 },
        height: { ideal: 1440 },
        ...(id ? { deviceId: { exact: id } } : {}),
      },
    })
    if (version !== revision) {
      s.getTracks().forEach((track) => track.stop())
      return
    }
    stream = s
    const track = s.getVideoTracks()[0]
    track.onended = () => {
      if (version === revision) {
        stop()
        error.value = t('摄像头已断开或正在使用，请检查设备')
      }
    }
    selected.value = track.getSettings().deviceId || id
    await nextTick()
    if (version !== revision) return
    video.value!.srcObject = s
    await video.value!.play()
    if (version !== revision) return
    ready.value = true
    const list = await navigator.mediaDevices.enumerateDevices().catch(() => [])
    if (version === revision)
      devices.value = list
        .filter((d) => d.kind === 'videoinput' && d.deviceId)
        .map((d, i) => ({ value: d.deviceId, label: d.label || t('摄像头') + ' ' + (i + 1) }))
  } catch (e) {
    if (version !== revision) return
    stop()
    error.value =
      e instanceof DOMException && e.name === 'NotAllowedError'
        ? t('请在浏览器中允许访问摄像头')
        : t('摄像头已断开或正在使用，请检查设备')
  }
}
function shoot() {
  const v = video.value
  if (!ready.value || !v?.videoWidth) return
  try {
    image.value = encode(v, v.videoWidth, v.videoHeight)
    stop()
  } catch {
    error.value = t('请重新选择图片')
  }
}
async function read(file?: File) {
  if (!file || props.disabled || active.value) return
  error.value = ''
  active.value = true
  const version = ++revision
  try {
    if (
      !['image/jpeg', 'image/png', 'image/webp'].includes(file.type) ||
      file.size > 15 * 1024 * 1024
    )
      throw new Error()
    const bitmap = await createImageBitmap(file)
    try {
      if (version === revision) image.value = encode(bitmap, bitmap.width, bitmap.height)
    } finally {
      bitmap.close()
    }
  } catch {
    if (version === revision) {
      image.value = ''
      error.value = t('请选择不超过 15 MB 的 JPG、PNG 或 WebP 图片')
    }
  } finally {
    if (version === revision) active.value = false
  }
}
function choose(event: Event) {
  const input = event.target as HTMLInputElement
  read(input.files?.[0])
  input.value = ''
}
function drop(event: DragEvent) {
  dragging.value = false
  read(event.dataTransfer?.files[0])
}
function received(data: string) {
  image.value = data
  stop()
}
function pair() {
  error.value = ''
  pairing.value = active.value = true
}
function paste(event: ClipboardEvent) {
  const file = Array.from(event.clipboardData?.files ?? []).find((f) => f.type.startsWith('image/'))
  if (!file || props.disabled || active.value) return
  event.preventDefault()
  read(file)
}
function hide() {
  if (document.hidden && capture.value) stop()
}
onMounted(() => {
  document.addEventListener('paste', paste)
  document.addEventListener('visibilitychange', hide)
})
onBeforeUnmount(() => {
  stop()
  document.removeEventListener('paste', paste)
  document.removeEventListener('visibilitychange', hide)
})
</script>
<template>
  <div
    class="source"
    :class="{ dragging }"
    @dragover.prevent="dragging = !disabled && !active"
    @dragleave="dragging = false"
    @drop.prevent="drop"
  >
    <template v-if="capture">
      <video ref="video" autoplay playsinline muted :aria-label="t('摄像头')" />
      <small v-if="!ready">{{ t('等待摄像头权限') }}</small>
      <AppSelect
        v-if="devices.length > 1"
        :model-value="selected"
        :options="devices"
        :label="t('摄像头')"
        :disabled="!ready"
        @update:model-value="webcam"
      />
      <div class="buttons">
        <button type="button" @click="stop">{{ t('关闭摄像头') }}</button>
        <button type="button" class="primary" :disabled="!ready" @click="shoot">
          {{ t('拍摄') }}
        </button>
      </div>
    </template>
    <PhotoReceiver
      v-else-if="pairing"
      @received="received"
      @cancel="stop"
    />
    <template v-else>
      <img v-if="image" :src="image" :alt="t('图片预览')" />
      <AppIcon v-else name="camera" :size="38" />
      <input
        hidden
        type="file"
        ref="camera"
        accept="image/*"
        capture="environment"
        @change="choose"
      />
      <input
        hidden
        type="file"
        ref="files"
        accept="image/jpeg,image/png,image/webp"
        @change="choose"
      />
      <div class="buttons">
        <button
          type="button"
          :disabled="disabled || active"
          @click="mobile ? camera?.click() : webcam(selected)"
        >
          {{ image ? t('重拍') : t('拍照') }}
        </button>
        <button type="button" :disabled="disabled || active" @click="files?.click()">
          {{ t('选择图片') }}
        </button>
        <button
          v-if="!mobileOnly && !mobile"
          type="button"
          :disabled="disabled || active"
          @click="pair"
        >
          {{ t('手机扫码拍照') }}
        </button>
      </div>
      <small v-if="!mobile">{{ t('可拖放图片到这里，或按 Ctrl / ⌘ + V 粘贴') }}</small>
    </template>
    <p v-if="error" role="alert" class="danger">{{ error }}</p>
  </div>
</template>
<style scoped>
.source {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  justify-items: center;
  gap: 12px;
  background: var(--tint);
  padding: 16px;
  color: var(--blue);
  border: 1px dashed var(--line);
  border-radius: 14px;
  text-align: center;
}
.dragging {
  outline: 2px solid var(--blue);
}
.buttons {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px;
}
video,
img {
  width: 100%;
  max-height: 38vh;
  object-fit: contain;
  border-radius: 10px;
}
input[hidden] {
  display: none;
}
small {
  color: var(--muted);
}
</style>
