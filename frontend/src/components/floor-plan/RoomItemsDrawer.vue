<script setup lang="ts">
import PhotoStock from '../PhotoStock.vue'
import { editStock } from '../../stores/account'
import { inject, ref, onMounted } from 'vue'
import { account, canUseAI } from '../../stores/account'
import { useRouter } from 'vue-router'
import { askAboutSpace, type SpaceQuestion } from '../../plugins/space'
import { inventory } from '../../stores/assistantPreferences'
import BaseDialog from '../BaseDialog.vue'
import ItemList from '../ItemList.vue'
import ItemDialog from '../ItemDialog.vue'
import AppIcon from '../AppIcon.vue'
import { type Item, assignedName } from '../../stores/house'
import { request } from '../../api/client'
import { t, quantity } from '../../i18n'
import { useStockPage } from '../../composables/useStockPage'
import StockPager from '../StockPager.vue'
const props = defineProps<{
  location: { name: string; roomId: number | null; furnitureId: number | null }
}>()
const emit = defineEmits<{ close: [] }>()
const router = useRouter()
const askInChat = inject(askAboutSpace, null)
function askHere(question = '') {
  const { name, furnitureId, roomId } = props.location
  const id = furnitureId ?? roomId
  if (!id || !spaceEnabled.value || !canUseAI.value || !inventory.value) return
  const place: SpaceQuestion = {
    kind: furnitureId ? 'furniture' : 'room',
    id,
    label: furnitureId && roomId ? assignedName(roomId) + ' / ' + name : name,
    question,
  }
  if (askInChat) {
    if (askInChat(place)) emit('close')
  } else {
    void router.push({
      path: '/assistant',
      state: { spaceOwner: account.value?.id, spacePlace: { ...place } },
    })
  }
}
const q = ref(''),
  selected = ref<Item>()
const moving = ref(false)
const {
  rows: list,
  quantity: count,
  busy,
  error,
  refresh,
  page,
  pages,
} = useStockPage(() => {
  const { roomId, furnitureId } = props.location
  const filter = new URLSearchParams({ q: q.value.trim() })
  if (furnitureId != null)
    filter.set(
      moving.value && editStock.value ? 'excludeFurniture' : 'furnitureId',
      String(furnitureId),
    )
  else if (roomId != null) filter.set('roomId', String(roomId))
  else return null
  return filter.toString()
})
function toggleMove() {
  moving.value = !moving.value
  q.value = ''
}
const spaceEnabled = ref(false)
onMounted(async () => {
  if (!canUseAI.value || !inventory.value) return
  try {
    const plugins = await request<{ id: string; enabled: boolean }[]>('/plugins')
    spaceEnabled.value = plugins.some((p) => p.id === 'space' && p.enabled)
  } catch {
    /* Inventory remains available without the optional plugin. */
  }
})
function selectItem(item: Item) {
  if (!moving.value || !editStock.value) {
    selected.value = item
    return
  }
  toggleMove()
  selected.value = {
    ...item,
    roomId: props.location.roomId ?? item.roomId,
    furnitureId: props.location.furnitureId,
  }
}
function add() {
  q.value = ''
  selected.value = {
    id: -1,
    name: '',
    roomId: props.location.roomId,
    furnitureId: props.location.furnitureId,
    quantity: 1,
    description: null,
    imageUrl: null,
    expiresOn: null,
    remainingDays: null,
  }
}
</script>
<template>
  <BaseDialog drawer :title="location.name" @close="$emit('close')">
    <p class="muted">
      <template v-if="location.furnitureId && location.roomId">
        {{ assignedName(location.roomId) }} ·
      </template>
      {{ quantity(count) }}
    </p>
    <section v-if="spaceEnabled && canUseAI && inventory" class="ask-space">
      <button class="ask-main" @click="askHere()">
        <AppIcon name="assistant" />
        {{ t('针对此处提问') }}
        <AppIcon name="right" :size="15" />
      </button>
      <div class="shortcuts">
        <button @click="askHere(t('这里有哪些物品？'))">{{ t('查库存') }}</button>
        <button @click="askHere(t('未来七天有哪些物品到期？'))">{{ t('查临期') }}</button>
        <button @click="askHere(t('帮我检查需要补货的物品'))">{{ t('补货建议') }}</button>
      </div>
    </section>
    <div class="row section stock-actions">
      <input
        class="full"
        v-model.trim="q"
        :placeholder="t('搜索物品…')"
        :aria-label="t('搜索物品')"
      />
      <PhotoStock v-if="!moving" :room="location.roomId" :place="location.furnitureId" />
      <button v-if="editStock && !moving" class="primary" :disabled="busy" @click="add">
        <AppIcon name="plus" :size="16" />
        {{ t('添加物品') }}
      </button>
    </div>
    <button
      v-if="editStock && location.furnitureId"
      class="link"
      :aria-pressed="moving"
      @click="toggleMove"
    >
      {{ moving ? t('取消') + ' · ' + t('移入已有物品') : t('移入已有物品') }}
    </button>
    <p v-if="busy">{{ t('加载中') }}</p>
    <p v-else-if="error">
      {{ error }}
      <button @click="refresh">{{ t('重试') }}</button>
    </p>
    <ItemList v-else :room-grid="!location.furnitureId" :list="list" @edit="selectItem" />
    <StockPager v-model="page" :pages="pages" :busy="busy" />
    <ItemDialog v-if="selected" :item="selected" @close="selected = undefined" />
  </BaseDialog>
</template>
<style scoped>
.stock-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.stock-actions input {
  flex: 1 1 165px;
  min-width: 0;
}
.ask-space {
  background: var(--tint);
  border-radius: 15px;
  padding: 8px 12px 12px;
}
.ask-main {
  width: 100%;
  color: var(--blue);
  font-weight: 600;
  padding: 8px 0 12px;
}
.ask-main svg:last-child {
  margin-left: auto;
}
.shortcuts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.shortcuts button {
  background: var(--surface);
  font-size: 13px;
  flex: auto;
  padding: 8px;
}
</style>
