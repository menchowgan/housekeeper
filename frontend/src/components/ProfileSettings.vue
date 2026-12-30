<script setup lang="ts">
import { computed, ref, watch, onUnmounted } from 'vue'
import { profile, loadProfile, profileError, type Profile } from '../stores/profile'
import { account } from '../stores/account'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { notify } from '../composables/feedback'
import { t } from '../i18n'
import AppIcon from './AppIcon.vue'

const { busy, run, error } = useSubmit()
let pending: Blob | undefined
let preview = ''
function clearPreview() {
  if (preview) URL.revokeObjectURL(preview)
  preview = ''
  pending = undefined
}
onUnmounted(clearPreview)
function removeAvatar() {
  clearPreview()
  if (draft.value) draft.value.avatar = null
}
const fileInput = ref<HTMLInputElement>()
const draft = ref<Profile>()
const interest = ref('')
const name = computed(() => draft.value?.nickname.trim() || account.value?.username || '')
const roles = { USER: '普通用户', MEMBER: '会员用户', ADMIN: '管理员' } as const
const suggestions = ['烹饪', '阅读', '摄影', '旅行', '运动', '园艺', '音乐', '手工'] as const
function reset() {
  clearPreview()
  if (profile.value) draft.value = { ...profile.value, interests: [...profile.value.interests] }
  interest.value = ''
  error.value = ''
}
watch(profile, reset, { immediate: true })
const changed = computed(
  () =>
    !!interest.value.trim() ||
    draft.value?.nickname !== profile.value?.nickname ||
    draft.value?.avatar !== profile.value?.avatar ||
    JSON.stringify(draft.value?.interests) !== JSON.stringify(profile.value?.interests),
)
function contains(tag: string) {
  return draft.value?.interests.some((v) => v.toLowerCase() === tag.toLowerCase())
}
function add(text: string) {
  const tag = text.trim()
  if (!tag || !draft.value) return
  if (!contains(tag)) {
    if (draft.value.interests.length >= 12) {
      error.value = t('最多添加 12 个兴趣')
      return
    }
    draft.value.interests.push(tag)
  }
  error.value = ''
}
function remove(index: number) {
  draft.value?.interests.splice(index, 1)
  error.value = ''
}
function enter() {
  add(interest.value)
  if (!error.value) interest.value = ''
}
function onKey(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.isComposing) {
    event.preventDefault()
    enter()
  }
}
async function choose(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || !draft.value) return
  await run(async () => {
    if (
      !['image/png', 'image/jpeg', 'image/webp'].includes(file.type) ||
      file.size > 5 * 1024 * 1024
    )
      throw new Error(t('请选择 5 MB 以内的 JPG、PNG 或 WebP 图片'))
    const url = URL.createObjectURL(file)
    try {
      const image = new Image()
      image.src = url
      await image.decode()
      const side = Math.min(image.naturalWidth, image.naturalHeight)
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = 256
      const ctx = canvas.getContext('2d')!
      ctx.fillStyle = '#fff'
      ctx.fillRect(0, 0, 256, 256)
      ctx.drawImage(
        image,
        (image.naturalWidth - side) / 2,
        (image.naturalHeight - side) / 2,
        side,
        side,
        0,
        0,
        256,
        256,
      )
      const blob = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob(resolve, 'image/jpeg', 0.9),
      )
      if (!blob || blob.size > 135000) throw new Error()
      clearPreview()
      pending = blob
      preview = URL.createObjectURL(blob)
      draft.value!.avatar = preview
    } catch {
      throw new Error(t('无法读取图片，请换一张重试'))
    } finally {
      URL.revokeObjectURL(url)
    }
  })
}
function save() {
  if (!draft.value || busy.value) return
  if (interest.value.trim()) {
    enter()
    if (interest.value.trim()) return
  }
  const user = account.value
  void run(async () => {
    let body: Profile | FormData = draft.value!
    if (pending) {
      const data = new FormData()
      data.append(
        'profile',
        new Blob([JSON.stringify({ ...body, avatar: null })], { type: 'application/json' }),
      )
      data.append('avatar', pending, 'avatar.jpg')
      body = data
    }
    const result = await request<Profile>('/profile', 'PUT', body)
    if (user !== account.value) return
    profile.value = result
    notify(t('个人资料已保存'))
  })
}
</script>
<template>
  <p v-if="profileError" role="alert">
    {{ profileError }}
    <button @click="loadProfile">{{ t('重试') }}</button>
  </p>
  <form v-else-if="draft && account" @submit.prevent="save" class="profile-form">
    <fieldset :disabled="busy">
      <legend>{{ t('个人资料') }}</legend>
      <div class="identity">
        <div class="photo">
          <img v-if="draft.avatar" :src="draft.avatar" :alt="t('头像预览')" />
          <span v-else>{{ Array.from(name)[0]?.toUpperCase() }}</span>
        </div>
        <div class="info">
          <div class="name-line">
            <strong>{{ name }}</strong>
            <small>{{ t(roles[account.role]) }}</small>
          </div>
          <p class="muted">{{ t('用户名') }} · {{ account.username }}</p>
          <div class="buttons">
            <input
              ref="fileInput"
              hidden
              type="file"
              accept="image/jpeg,image/png,image/webp"
              @change="choose"
            />
            <button type="button" class="link" @click="fileInput?.click()">
              {{ draft.avatar ? t('更换头像') : t('上传头像') }}
            </button>
            <button v-if="draft.avatar" type="button" class="link danger" @click="removeAvatar">
              {{ t('移除头像') }}
            </button>
          </div>
        </div>
      </div>
      <p class="muted note">{{ t('支持 JPG、PNG、WebP，最大 5 MB，自动居中裁剪') }}</p>
      <label>
        <span class="between">
          {{ t('昵称') }}
          <small class="muted">{{ draft.nickname.length }} / 32</small>
        </span>
        <input
          v-model="draft.nickname"
          :aria-label="t('昵称')"
          maxlength="32"
          :placeholder="t('留空时显示登录用户名')"
          autocomplete="nickname"
        />
      </label>
      <div class="between">
        <label for="profile-interest">{{ t('兴趣爱好') }}</label>
        <small class="muted">{{ draft.interests.length }} / 12</small>
      </div>
      <div class="tags" v-if="draft.interests.length">
        <button
          type="button"
          v-for="(tag, i) in draft.interests"
          :key="tag"
          :aria-label="t('移除兴趣') + ' ' + tag"
          @click="remove(i)"
        >
          {{ tag }}
          <AppIcon name="close" :size="13" />
        </button>
      </div>
      <div class="add">
        <input
          id="profile-interest"
          v-model="interest"
          maxlength="24"
          :placeholder="t('输入兴趣，按回车添加')"
          @keydown="onKey"
        />
        <button type="button" :disabled="!interest.trim()" @click="enter">
          {{ t('添加兴趣') }}
        </button>
      </div>
      <div class="suggestions" v-if="draft.interests.length < 12">
        <template v-for="label in suggestions" :key="label">
          <button v-if="!contains(t(label))" type="button" @click="add(t(label))">
            ＋ {{ t(label) }}
          </button>
        </template>
      </div>
      <p v-if="error" role="alert">{{ error }}</p>
      <div class="actions">
        <button type="button" :disabled="!changed" @click="reset">{{ t('重置') }}</button>
        <button type="submit" class="primary" :disabled="!changed">
          <AppIcon name="check" :size="16" />
          {{ t('保存资料') }}
        </button>
      </div>
    </fieldset>
  </form>
  <p v-else>{{ t('加载中') }}</p>
</template>
<style scoped>
.profile-form {
  max-width: 720px;
}
fieldset {
  border: 0;
  margin: 0;
  min-width: 0;
  padding: 0;
}
legend {
  font-size: 19px;
  font-weight: 650;
  padding: 0;
  margin-bottom: 18px;
}
.identity,
.name-line,
.buttons,
.tags,
.add,
.suggestions,
.actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.identity {
  gap: 20px;
  padding: 19px;
  background: linear-gradient(120deg, var(--tint), var(--surface));
  border: 1px solid var(--line);
  border-radius: 16px;
}
.photo,
.photo img {
  width: 86px;
  height: 86px;
  border-radius: 50%;
}
.photo {
  flex: none;
  display: grid;
  place-items: center;
  background: var(--blue);
  color: white;
  font-size: 32px;
  font-weight: 650;
  box-shadow: 0 0 0 4px var(--surface);
}
.name-line,
.buttons,
.tags,
.suggestions {
  flex-wrap: wrap;
}
.info {
  min-width: 0;
  overflow-wrap: anywhere;
}
.info strong {
  font-size: 18px;
}
.name-line small {
  color: var(--blue);
  background: var(--surface);
  padding: 2px 9px;
  border-radius: 14px;
}
.buttons {
  margin-top: 5px;
}
.buttons button {
  padding: 2px 0;
}
.note {
  font-size: 12px;
  margin-top: 9px;
}
label,
.between {
  font-weight: 600;
}
label {
  gap: 9px;
  margin: 22px 0 15px;
}
.between label {
  margin: 6px 0 10px;
}
.add input {
  flex: 1;
  width: 0;
}
.add button,
.tags button {
  background: var(--tint);
  color: var(--blue);
  font-weight: 550;
}
.tags {
  margin-bottom: 10px;
}
.tags button,
.suggestions button {
  padding: 5px 10px;
  border-radius: 18px;
  font-size: 13px;
  white-space: normal;
  overflow-wrap: anywhere;
  max-width: 100%;
}
.suggestions {
  margin-top: 12px;
  gap: 7px;
}
.suggestions button {
  border: 1px solid var(--outline);
}
.actions {
  border-top: 1px solid var(--line);
  padding-top: 18px;
  margin-top: 26px;
  justify-content: flex-end;
}
.actions .primary {
  width: auto;
  margin: 0;
  padding-inline: 20px;
}
@media (max-width: 540px) {
  .photo,
  .photo img {
    width: 62px;
    height: 62px;
  }
  .identity {
    padding: 14px;
    gap: 14px;
  }
  .buttons {
    gap: 6px;
  }
  .add {
    flex-wrap: wrap;
  }
  .add input {
    min-width: 135px;
  }
}
</style>
