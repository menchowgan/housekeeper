<script setup lang="ts">
import AppIcon from './AppIcon.vue'
import { newPresetId, downloadPrompts, exportPresets, importPrompts } from './promptFiles'
import AppSelect from './AppSelect.vue'
import { computed, ref, onMounted, onBeforeUnmount, onActivated, nextTick } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { notify } from '../composables/feedback'
import { providerName } from '../stores/session'
import { t } from '../i18n'
import PromptPreview from './PromptPreview.vue'
import {
  tasks,
  triggers,
  variables,
  valid,
  type Book,
  type Group,
  type Entry,
  type Preset,
} from './promptLibrary'

const taskOptions = computed(() =>
  (Object.keys(tasks) as Entry['task'][]).map((value) => ({ value, label: t(tasks[value]) })),
)
const triggerOptions = computed(() =>
  (Object.keys(triggers) as Entry['trigger'][]).map((value) => ({
    value,
    label: t(triggers[value]),
  })),
)
const props = defineProps<{ provider: string }>()
const path = '/assistant/presets?provider=' + encodeURIComponent(props.provider)
const { busy, error, run } = useSubmit()
const book = ref<Book>()
const template = ref<Preset>()
const saved = ref('')
const selected = ref('')
const preset = computed(() => book.value?.presets.find((p) => p.id === selected.value))
const entry = ref<Entry>()
const editor = ref<HTMLTextAreaElement>()
const dirty = computed(() => book.value && JSON.stringify(book.value) !== saved.value)
const bad = computed(() => book.value?.presets.find((p) => !valid(p)))
const standard = computed(
  () =>
    template.value?.groups.flatMap((g) => g.entries).find((e) => e.task === entry.value?.task)
      ?.text,
)
const confirmation = ref<HTMLElement>()
const deleteTarget = ref<Preset | Group | Entry>()
const idMap = new WeakMap<object, number>()
let nextId = 0
function key(item: object) {
  if (!idMap.has(item)) idMap.set(item, ++nextId)
  return idMap.get(item)
}
const expanded = ref(new Set<Group>())
function collapse() {
  expanded.value.clear()
  entry.value = undefined
}
onActivated(collapse)
function toggleGroup(g: Group) {
  if (expanded.value.has(g)) {
    expanded.value.delete(g)
    if (entry.value && g.entries.includes(entry.value)) entry.value = undefined
  } else expanded.value.add(g)
}

const fileInput = ref<HTMLInputElement>()
const appendGroups = ref(false)
function openFile(append: boolean) {
  appendGroups.value = append
  fileInput.value?.click()
}
function readFile() {
  const input = fileInput.value
  const file = input?.files?.[0]
  if (!file || !input || !book.value || !preset.value) return
  input.value = ''
  const draft = book.value
  const target = preset.value
  void run(async () => {
    const { next, selected: id } = await importPrompts(file, draft, target, appendGroups.value)
    book.value = next
    choose(id)
    notify(t('导入完成，请检查内容后保存全部修改。'))
  })
}
function choose(id: string) {
  selected.value = id
  collapse()
  deleteTarget.value = undefined
}
function apply(data: Book) {
  saved.value = JSON.stringify(data)
  book.value = data
  choose(data.presets.some((p) => p.id === selected.value) ? selected.value : data.defaultId)
}
function load() {
  void run(async () => {
    const data = await request<{ book: Book; template: Preset }>(path)
    template.value = data.template
    apply(data.book)
  })
}
onMounted(load)
function save() {
  if (!book.value || bad.value || !dirty.value) return
  void run(async () => {
    const data = await request<Book>(path, 'PUT', book.value)
    apply(data)
    window.dispatchEvent(new Event('hk-prompts-saved'))
    notify(t('已保存设置'))
  })
}
function create(copy: boolean) {
  const source = copy ? preset.value : template.value
  if (!source || !book.value) return
  const next: Preset = JSON.parse(JSON.stringify(source))
  next.id = newPresetId()
  next.name = copy
    ? source.name.slice(0, 50) + ' · ' + t('副本')
    : t('新预设') + ' ' + (book.value.presets.length + 1)
  book.value.presets.push(next)
  choose(next.id)
}
function confirmRemove(item: Preset | Group | Entry) {
  deleteTarget.value = item
  void nextTick(() => confirmation.value?.scrollIntoView({ block: 'nearest' }))
}
function remove() {
  const target = deleteTarget.value
  const draft = book.value
  const current = preset.value
  if (!target || !draft || !current) return
  if ('groups' in target) {
    if (draft.presets.length <= 1) return
    draft.presets = draft.presets.filter((p) => p !== target)
    if (draft.defaultId === target.id) draft.defaultId = draft.presets[0].id
    choose(draft.defaultId)
  } else if ('entries' in target) {
    if (current.groups.length <= 1) return
    expanded.value.delete(target)
    current.groups = current.groups.filter((g) => g !== target)
    if (entry.value && target.entries.includes(entry.value)) entry.value = undefined
  } else {
    for (const g of current.groups) g.entries = g.entries.filter((e) => e !== target)
    if (entry.value === target) entry.value = undefined
  }
  deleteTarget.value = undefined
}
function addEntry(group: Group) {
  expanded.value.add(group)
  group.entries.push({
    title: t('新条目'),
    text: '',
    task: 'chat',
    enabled: true,
    trigger: 'always',
    keywords: '',
  })
  entry.value = group.entries[group.entries.length - 1]
  void nextTick(() => editor.value?.focus())
}
function addGroup() {
  const groups = preset.value!.groups
  groups.push({ name: t('新分组'), entries: [], enabled: true })
  addEntry(groups[groups.length - 1])
}
function insert(name: string) {
  const area = editor.value
  if (!area || !entry.value) return
  const macro = '{{' + name + '}}'
  if (area.value.length + macro.length - (area.selectionEnd - area.selectionStart) > 3000) return
  area.setRangeText(macro, area.selectionStart, area.selectionEnd, 'end')
  entry.value.text = area.value
  area.focus()
}
function move<T>(list: T[], from: number, to: number) {
  if (to < 0 || to >= list.length || from === to) return
  list.splice(to, 0, list.splice(from, 1)[0])
}
const sorting = ref<{ from: number; to: number; offset: number; index?: number; slot?: number }>()
const groupSort = computed(() => sorting.value?.index === undefined ? sorting.value : undefined)
const entrySort = computed(() => sorting.value?.index !== undefined ? sorting.value : undefined)
let pointer: { id: number; from: number; index?: number; start: number; y: number; scroll: number; rows: HTMLElement[] } | undefined
let frame = 0
let suppressToggle = false

function clickGroup(e: MouseEvent, group: Group) {
  if (e.detail === 0 || !suppressToggle) toggleGroup(group)
}

function clickEntry(e: MouseEvent, item: Entry) {
  if (!suppressToggle || !e.detail) entry.value = entry.value === item ? undefined : item
}

function grabRow(e: PointerEvent, from: number, index?: number) {
  if (busy.value || pointer || !e.isPrimary || e.button !== 0) return
  suppressToggle = false
  const target = e.target as Element
  if (target.closest('input, button:not(.toggle, .title)')) return
  const header = e.currentTarget as HTMLElement
  const rows = Array.from(header.closest('fieldset')!.querySelectorAll<HTMLElement>(':scope > .group'))
  if (index === undefined && rows.length < 2) return
  const capture = target.closest('.toggle, .title') ?? header
  capture.setPointerCapture(e.pointerId)
  pointer = { id: e.pointerId, from, index, start: e.clientY, y: e.clientY, scroll: window.scrollY, rows }
  window.addEventListener('keydown', cancelOnEscape)
  window.addEventListener('blur', cancelSort)
}

function trackRow(e: PointerEvent) {
  if (!pointer || pointer.id !== e.pointerId) return
  if (!sorting.value) {
    if (Math.abs(e.clientY - pointer.start) < 5) return
    suppressToggle = true
    sorting.value = { from: pointer.from, index: pointer.index, to: pointer.from, offset: 0 }
  }
  pointer.y = e.clientY
  if (!frame) frame = requestAnimationFrame(positionRow)
}

function positionRow() {
  const state = sorting.value
  if (!pointer || !state) return
  const { rows, y, start, scroll } = pointer
  const edge = 80
  const speed = y < edge ? y - edge : Math.max(0, y - window.innerHeight + edge)
  const previousScroll = window.scrollY
  if (speed) window.scrollBy(0, Math.max(-16, Math.min(16, speed / 4)))
  state.offset = y - start + window.scrollY - scroll
  if (state.index === undefined) {
    state.to = rows.filter((row, i) => {
      if (i === state.from) return false
      const rect = row.getBoundingClientRect()
      return y > rect.top + rect.height / 2
    }).length
  } else {
    const target = rows.findIndex(row => y <= row.getBoundingClientRect().bottom)
    state.to = target < 0 ? rows.length - 1 : target
    const modules = rows[state.to].querySelectorAll<HTMLElement>(':scope > .module')
    const entries = preset.value!.groups[state.to].entries
    // Dropping on a collapsed group appends to it.
    state.slot = modules.length ? Array.from(modules).filter(row => {
      const rect = row.getBoundingClientRect()
      return y > rect.top + rect.height / 2
    }).length : entries.length
    if (state.from !== state.to && entries.length >= 40) state.slot = undefined
  }
  frame = window.scrollY !== previousScroll ? requestAnimationFrame(positionRow) : 0
}

function cancelOnEscape(e: KeyboardEvent) {
  if (e.key === 'Escape') cancelSort()
}
function cancelSort() {
  cancelAnimationFrame(frame)
  frame = 0
  pointer = undefined
  sorting.value = undefined
  window.removeEventListener('keydown', cancelOnEscape)
  window.removeEventListener('blur', cancelSort)
}
onBeforeUnmount(cancelSort)

function finishRow(e: PointerEvent) {
  if (pointer?.id !== e.pointerId) return
  if (preset.value && sorting.value) {
    cancelAnimationFrame(frame)
    pointer.y = e.clientY
    positionRow()
    const { from, to, index, slot } = sorting.value
    const groups = preset.value.groups
    if (index === undefined) move(groups, from, to)
    else if (slot !== undefined) {
      if (from === to) move(groups[from].entries, index, slot > index ? slot - 1 : slot)
      else {
        expanded.value.add(groups[to])
        const [item] = groups[from].entries.splice(index, 1)
        groups[to].entries.splice(slot, 0, item)
      }
    }
  }
  cancelSort()
}

</script>
<template>
  <div class="prompt-container">
    <section class="studio">
      <div class="row">
        <strong>{{ t('提示词管理') }}</strong>
        <small>{{ providerName(provider) }} · {{ dirty ? t('待保存') : t('使用中') }}</small>
      </div>
      <p v-if="error" role="alert">
        {{ error }}
        <button v-if="!book" @click="load">{{ t('重试') }}</button>
      </p>
      <p v-if="!book && busy">{{ t('加载中') }}</p>
      <fieldset v-if="book && preset" :disabled="busy">
        <div class="row">
          <AppSelect
            class="grow"
            :label="t('提示词预设')"
            :model-value="selected"
            @update:model-value="choose"
            :options="
              book.presets.map((p) => ({
                value: p.id,
                label: (p.id === book!.defaultId ? '★ ' : '') + p.name,
              }))
            "
          />
          <button :disabled="book.presets.length >= 24" @click="create(false)">
            ＋ {{ t('新建预设') }}
          </button>
          <button :disabled="book.presets.length >= 24" @click="create(true)">
            {{ t('复制预设') }}
          </button>
        </div>
        <div class="row">
          <input
            v-model="preset.name"
            class="grow"
            maxlength="60"
            :aria-label="t('预设名称')"
            :placeholder="t('预设名称')"
          />
          <button :disabled="preset.id === book.defaultId" @click="book.defaultId = preset.id">
            {{ t(preset.id === book.defaultId ? '已设为默认' : '设为默认') }}
          </button>
          <button :disabled="book.presets.length <= 1" @click="confirmRemove(preset)">
            {{ t('删除预设') }}
          </button>
        </div>
        <div class="transfer">
          <input
            ref="fileInput"
            type="file"
            hidden
            accept=".json,application/json"
            @change="readFile"
          />
          <div class="row">
            <button @click="openFile(false)">{{ t('导入 JSON') }}</button>
            <button :disabled="!valid(preset)" @click="exportPresets([preset], preset.id)">
              <AppIcon name="download" :size="15" />
              {{ t('导出预设') }}
            </button>
            <button :disabled="!!bad" @click="exportPresets(book.presets, book.defaultId)">
              {{ t('导出全部') }}
            </button>
          </div>
          <p>{{ t('导入预设会新增副本，保存后使用文件中的默认预设。追加分组不会更改默认预设。') }}</p>
        </div>
        <aside v-if="deleteTarget" ref="confirmation" role="alert">
          {{ t('确认删除') }} ·
          {{ 'title' in deleteTarget ? deleteTarget.title : deleteTarget.name }}
          <p v-if="'groups' in deleteTarget">{{ t('保存后，绑定此预设的会话将跟随默认预设。') }}</p>
          <div class="row">
            <button @click="deleteTarget = undefined">{{ t('取消') }}</button>
            <button class="danger" @click="remove">{{ t('确认删除') }}</button>
          </div>
        </aside>
        <div class="row">
          <small>{{ t('按住分组或条目标题拖动排序，或使用上下箭头。') }}</small>
          <button
            :disabled="preset.groups.length >= 20"
            :title="t('从单个预设或分组 JSON 文件追加分组')"
            @click="openFile(true)"
          >
            {{ t('追加分组') }}
          </button>
          <button :disabled="preset.groups.length >= 20" @click="addGroup">
            ＋ {{ t('新增分组') }}
          </button>
        </div>
        <section
          class="group"
          v-for="(g, i) in preset.groups"
          :key="key(g)"
          :class="{
            'entry-source': entrySort?.from === i,
            'entry-target': entrySort?.to === i && entrySort.slot !== undefined && (!expanded.has(g) || !g.entries.length),
            moving: groupSort?.from === i,
            before: groupSort?.to === i && i < groupSort.from,
            after: groupSort?.to === i && i > groupSort.from,
          }"
          :style="groupSort?.from === i ? { transform: 'translateY(' + groupSort.offset + 'px)' } : undefined"
        >
          <div
            class="row grouphead"
            @pointerdown="grabRow($event, i)"
            @pointermove="trackRow"
            @pointerup="finishRow"
            @pointercancel="cancelSort"
            @lostpointercapture="pointer?.id === $event.pointerId && cancelSort()"
          >
            <input type="checkbox" v-model="g.enabled" :aria-label="t('启用分组') + g.name" />
            <button
              class="grow toggle"
              :aria-expanded="expanded.has(g)"
              :aria-label="t(expanded.has(g) ? '收起分组' : '展开分组') + ' ' + g.name"
              @click="clickGroup($event, g)"
            >
              <AppIcon :name="expanded.has(g) ? 'down' : 'right'" :size="16" />
              <span>{{ g.name || t('分组名称') }}</span>
              <small>{{ g.entries.length }}</small>
            </button>
            <button
              :aria-label="t('上移')"
              :disabled="i === 0"
              @click="move(preset.groups, i, i - 1)"
            >
              ↑
            </button>
            <button
              :aria-label="t('下移')"
              :disabled="i === preset.groups.length - 1"
              @click="move(preset.groups, i, i + 1)"
            >
              ↓
            </button>
            <button
              :aria-label="t('删除分组')"
              :disabled="preset.groups.length <= 1"
              @click="confirmRemove(g)"
            >
              ×
            </button>
          </div>
          <template v-if="expanded.has(g)">
            <div class="row group-tools">
              <input
                class="grow"
                v-model="g.name"
                :aria-label="t('分组名称')"
                :placeholder="t('分组名称')"
                maxlength="60"
              />
              <button
                :disabled="!valid({ ...preset, groups: [g] })"
                @click="downloadPrompts(g.name, { groups: [g] })"
              >
                <AppIcon name="download" :size="15" />
                {{ t('导出分组') }}
              </button>
            </div>
            <div
              v-for="(item, j) in g.entries"
              :key="key(item)"
              class="module"
              :class="{
                before: entrySort?.to === i && entrySort.slot === j,
                after: entrySort?.to === i && entrySort.slot === j + 1 && j === g.entries.length - 1,
              }"
            >
              <div
                class="row item"
                :class="{
                  active: entry === item, dim: !g.enabled || !item.enabled,
                  moving: entrySort?.from === i && entrySort.index === j,
                }"
                :style="entrySort?.from === i && entrySort.index === j ? { transform: 'translateY(' + entrySort.offset + 'px)' } : undefined"
                @pointerdown="grabRow($event, i, j)"
                @pointermove="trackRow"
                @pointerup="finishRow"
                @pointercancel="cancelSort"
                @lostpointercapture="pointer?.id === $event.pointerId && cancelSort()"
              >
                <input
                  type="checkbox"
                  v-model="item.enabled"
                  :aria-label="t('启用条目') + item.title"
                />
                <button
                  class="grow title"
                  :aria-expanded="entry === item"
                  @click="clickEntry($event, item)"
                >
                  {{ item.title || t('新条目') }}
                  <small v-if="item.title !== t(tasks[item.task])">{{ t(tasks[item.task]) }}</small>
                </button>
                <button :aria-label="t('上移')" :disabled="!j" @click="move(g.entries, j, j - 1)">
                  ↑
                </button>
                <button
                  :aria-label="t('下移')"
                  :disabled="j === g.entries.length - 1"
                  @click="move(g.entries, j, j + 1)"
                >
                  ↓
                </button>
                <button :aria-label="t('删除条目')" @click="confirmRemove(item)">×</button>
              </div>
              <div v-if="entry === item" class="edit">
                <input
                  v-model="item.title"
                  maxlength="60"
                  :aria-label="t('条目名称')"
                  :placeholder="t('条目名称')"
                />
                <div class="pair">
                  <label>
                    {{ t('任务类型') }}
                    <AppSelect v-model="item.task" :label="t('任务类型')" :options="taskOptions" />
                  </label>
                  <label>
                    {{ t('触发条件') }}
                    <AppSelect
                      v-model="item.trigger"
                      :label="t('触发条件')"
                      :options="triggerOptions"
                    />
                  </label>
                </div>
                <input
                  v-if="item.trigger === 'keyword'"
                  v-model="item.keywords"
                  maxlength="160"
                  :placeholder="t('多个关键词用逗号分隔，任一命中即可')"
                  :aria-label="t('包含关键词')"
                />
                <textarea
                  :ref="
                    (el) => {
                      if (el) editor = el as HTMLTextAreaElement
                    }
                  "
                  id="prompt-editor"
                  :aria-label="t('系统提示词')"
                  rows="5"
                  v-model="item.text"
                  maxlength="3000"
                />
                <div class="row">
                  <AppSelect
                    class="grow"
                    :label="t('插入变量')"
                    :placeholder="'＋ ' + t('插入变量')"
                    model-value=""
                    @update:model-value="insert"
                    :options="
                      Object.entries(variables).map(([value, name]) => ({
                        value,
                        label: t(name) + ' · ' + value,
                      }))
                    "
                  />
                  <small>{{ item.text.length }} / 3000</small>
                </div>
                <details>
                  <summary>{{ t('查看默认提示词') }}</summary>
                  <p>{{ standard }}</p>
                  <button @click="item.text = standard || ''">{{ t('恢复本项默认') }}</button>
                </details>
              </div>
            </div>
            <button class="add" :disabled="g.entries.length >= 40" @click="addEntry(g)">
              ＋ {{ t('新增条目') }}
            </button>
          </template>
        </section>
        <p>{{ t('条件按关键词匹配。库存变量仅用于获授权的对话，分区列表最多 50 项。') }}</p>
        <p>
          {{ t('权限、入库确认和输出格式规则由系统附加。提示词会发送给对应模型，请勿填写密钥。') }}
        </p>
        <p role="alert" v-if="bad">
          {{ bad.name }} · {{ t('请填写名称、正文及触发关键词，每套最多 80 条。') }}
        </p>
        <div class="row save">
          <button :disabled="!dirty" @click="apply(JSON.parse(saved))">
            {{ t('撤销全部修改') }}
          </button>
          <button class="primary" :disabled="!!bad || !dirty" @click="save">
            {{ t('保存全部修改') }}
          </button>
        </div>
      </fieldset>
      <PromptPreview v-if="preset" :preset="preset" :provider="provider" />
    </section>
  </div>
</template>
<style scoped>
.studio,
fieldset,
.edit {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  min-width: 0;
  padding: 0;
  margin: 0;
  border: none;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.row {
  display: flex;
  align-items: center;
  gap: 7px;
  justify-content: space-between;
  flex-wrap: wrap;
}
.grow {
  flex: 1;
  min-width: 0;
}
button,
input,
textarea {
  font: inherit;
  color: inherit;
  min-width: 0;
}
input:not([type]),
textarea {
  width: 100%;
  border: 1px solid var(--outline);
  padding: 10px;
  background: var(--surface);
  border-radius: 10px;
}
input[type='checkbox'] {
  accent-color: var(--blue);
  width: 16px;
  height: 16px;
  margin: 0;
}
textarea {
  resize: vertical;
  line-height: 1.65;
}
button {
  padding: 9px 10px;
  font-size: 13px;
}
button.primary {
  color: white;
}
small,
p,
details {
  font-size: 12px;
  line-height: 1.65;
  color: var(--muted);
}
summary,
.add {
  color: var(--blue);
  cursor: pointer;
}
.group,
aside {
  border: 1px solid var(--outline);
  border-radius: 14px;
  overflow: hidden;
}
aside {
  background: var(--surface);
  padding: 14px;
  position: sticky;
  top: 8px;
  z-index: 2;
}
.grouphead,
.item {
  padding: 7px 10px;
  flex-wrap: nowrap;
  gap: 6px;
}
.grouphead {
  background: var(--tint);
}
.group-tools {
  padding: 10px;
  border-bottom: 1px solid var(--outline);
}
.transfer {
  padding: 8px 0;
  border-block: 1px solid var(--outline);
}
.transfer .row {
  justify-content: flex-start;
}
.transfer p {
  margin: 4px 0;
}
.transfer button,
.group-tools button {
  color: var(--blue);
  gap: 5px;
}
.grouphead button.toggle {
  font-size: 14px;
  font-weight: 600;
  justify-content: flex-start;
  min-width: 0;
}
.toggle span {
  overflow: hidden;
  text-overflow: ellipsis;
}
.toggle small {
  margin-left: auto;
}
.toggle:hover {
  color: var(--blue);
}
.grouphead, .item {
  touch-action: none;
  user-select: none;
  -webkit-touch-callout: none;
}
.grouphead, .grouphead button.toggle, .item, .item button.title {
  cursor: grab;
}
.group.entry-source { overflow: visible; }
.group.entry-target { outline: 2px solid var(--blue); }
.group.moving, .item.moving {
  position: relative;
  z-index: 3;
  background: var(--surface);
  border-color: var(--blue);
  opacity: .85;
  box-shadow: 0 6px 20px #11234a24;
}
.moving .grouphead, .moving .grouphead button.toggle, .item.moving, .item.moving button.title { cursor: grabbing; }
.group.before { box-shadow: 0 -4px var(--blue); }
.group.after { box-shadow: 0 4px var(--blue); }
.module.before { box-shadow: inset 0 3px var(--blue); }
.module.after { box-shadow: inset 0 -3px var(--blue); }
.grouphead button,
.item button {
  background: none;
  box-shadow: none;
  padding: 5px;
  border: none;
  min-width: 24px;
  font-size: 16px;
}
.item .title {
  font-size: 14px;
  text-align: left;
  white-space: normal;
  overflow-wrap: anywhere;
}
.item.active .title {
  color: var(--blue);
  font-weight: 600;
}
.dim .title {
  opacity: 0.6;
}
.module {
  border-bottom: 1px solid var(--outline);
}
.edit {
  padding: 6px 14px 14px;
  gap: 9px;
}
.pair {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
label {
  display: grid;
  gap: 5px;
  font-size: 13px;
  min-width: 0;
}
.add {
  background: transparent;
  box-shadow: none;
  margin: 2px 8px;
}
.save {
  background: var(--surface);
  padding: 6px 0;
  position: sticky;
  bottom: 0;
  z-index: 1;
}
@media (max-width: 540px) {
  .studio > fieldset > .row > .grow {
    flex-basis: 100%;
  }
  .row {
    gap: 4px;
  }
  .item,
  .grouphead {
    padding: 6px;
  }
  .edit {
    padding: 6px 9px 10px;
  }
}
.prompt-container {
  container-type: inline-size;
}
@container (min-width:810px) {
  .studio {
    grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr);
    column-gap: 24px;
    align-items: start;
  }
  .studio > .row,
  .studio > p {
    grid-column: 1/-1;
  }
  .studio > .preview {
    position: sticky;
    top: 84px;
    max-height: calc(100dvh - 108px);
    overflow: auto;
  }
}
@media (max-width: 820px) {
  .save {
    bottom: 66px;
  }
}
</style>
