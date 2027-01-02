<script setup lang="ts">
import { computed, ref } from 'vue'
import { overview, rooms } from '../stores/house'
import { t, locale } from '../i18n'
import AppIcon from './AppIcon.vue'

const palette = ['#527cf5', '#26b9a4', '#ffae54', '#9981f6', '#f37996', '#42bade']
const active = ref<string>()
const format = (n: number) => n.toLocaleString(locale.value)
const buckets = computed(() => {
  const rows = rooms.value.map(({ id, name }) => ({
    id: String(id),
    name,
    count: overview.value.rooms[id] ?? 0,
  }))
  const rest = overview.value.quantity - rows.reduce((sum, row) => sum + row.count, 0)
  if (rest > 0) rows.push({ id: 'none', name: t('未分区'), count: rest })
  let offset = 0
  return rows
    .sort((a, b) => b.count - a.count)
    .map((row, i) => {
      const share = overview.value.quantity ? (row.count / overview.value.quantity) * 100 : 0
      const start = offset
      offset += share
      return {
        ...row,
        start,
        share,
        color: row.id === 'none' ? '#93a3bc' : palette[i % palette.length],
      }
    })
})
const selected = computed(() => buckets.value.find((row) => row.id === active.value))
const used = computed(
  () => buckets.value.filter((row) => row.id !== 'none' && row.count > 0).length,
)
const expiry = computed(() => {
  const { quantity, soon, late } = overview.value
  return [
    { name: t('其他物品'), count: Math.max(0, quantity - soon - late), color: '#27b69e', path: '' },
    { name: t('即将到期'), count: soon, color: '#ffa544', path: '/expiry?status=soon' },
    { name: t('已过期'), count: late, color: '#f26b7f', path: '/expiry?status=late' },
  ]
})
</script>
<template>
  <div class="columns dashboard">
    <section class="card">
      <div class="between">
        <h2>{{ t('分区物品分布') }}</h2>
        <RouterLink class="link" to="/items">
          {{ t('查看全部') }}
          <AppIcon name="right" :size="15" />
        </RouterLink>
      </div>
      <div class="distribution">
        <RouterLink to="/items" class="ring">
          <svg viewBox="0 0 120 120" aria-hidden="true">
            <circle cx="60" cy="60" r="51" stroke="var(--line)" />
            <circle
              v-for="row in buckets"
              :key="row.id"
              cx="60"
              cy="60"
              r="51"
              pathLength="100"
              :stroke="row.color"
              :stroke-dasharray="row.share + ' 100'"
              :stroke-dashoffset="-row.start"
              :opacity="selected && selected.id !== row.id ? 0.25 : 1"
            />
          </svg>
          <strong>{{ format(selected?.count ?? overview.quantity) }}</strong>
          <span>{{ selected?.name ?? t('物品总数') }}</span>
        </RouterLink>
        <div v-if="buckets.length" class="ranking">
          <RouterLink
            v-for="row in buckets"
            :key="row.id"
            :to="{ path: '/items', query: { room: row.id } }"
            class="row"
            :title="row.name"
            :style="{ '--tone': row.color }"
            @mouseenter="active = row.id"
            @mouseleave="active = undefined"
            @focus="active = row.id"
            @blur="active = undefined"
          >
            <span class="label">{{ row.name }}</span>
            <span class="track"><i :style="{ width: row.share + '%' }" /></span>
            <b>{{ format(row.count) }}</b>
          </RouterLink>
        </div>
        <RouterLink v-else to="/rooms" class="link">
          {{ t('新增分区') }}
          <AppIcon name="right" :size="15" />
        </RouterLink>
      </div>
    </section>
    <section class="card summary">
      <RouterLink class="between" to="/rooms">
        <h2>
          {{ t('房屋分区') }}
          <b>{{ format(rooms.length) }}</b>
        </h2>
        <AppIcon name="right" :size="16" />
      </RouterLink>
      <div class="strip" aria-hidden="true">
        <i :style="{ width: (rooms.length ? (used / rooms.length) * 100 : 0) + '%' }" />
      </div>
      <div class="legend">
        <span>
          {{ t('有库存的分区') }}
          <b>{{ used }}</b>
        </span>
        <span>
          {{ t('空分区') }}
          <b>{{ rooms.length - used }}</b>
        </span>
      </div>
      <div class="between">
        <h2>{{ t('到期分布') }}</h2>
        <RouterLink class="link" to="/expiry">
          {{ t('查看全部') }}
          <AppIcon name="right" :size="15" />
        </RouterLink>
      </div>
      <div class="strip" aria-hidden="true">
        <i v-for="e in expiry" :key="e.name" :style="{ flex: e.count, background: e.color }" />
      </div>
      <div class="legend">
        <component
          v-for="e in expiry"
          :key="e.name"
          :is="e.path ? 'RouterLink' : 'span'"
          :to="e.path || undefined"
          :style="{ '--tone': e.color }"
        >
          {{ e.name }}
          <b>{{ format(e.count) }}</b>
        </component>
      </div>
    </section>
  </div>
</template>
<style scoped>
.dashboard {
  font-variant-numeric: tabular-nums;
}
a {
  color: inherit;
  text-decoration: none;
}
a:hover,
a.link {
  color: var(--blue);
}
a.link {
  display: inline-flex;
  align-items: center;
}
.distribution {
  display: grid;
  grid-template-columns: 36% minmax(0, 1fr);
  align-items: center;
  gap: 5%;
  margin-top: 14px;
  min-height: 180px;
}
.ring {
  position: relative;
  width: 100%;
  max-width: 180px;
  aspect-ratio: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  justify-self: center;
  container-type: inline-size;
}
.ring > svg {
  position: absolute;
  inset: 0;
  width: 100%;
  transform: rotate(-90deg);
  fill: none;
  stroke-width: 12;
}
circle {
  transition: opacity 0.16s;
}
strong {
  font-size: clamp(16px, 17cqw, 32px);
  max-width: 72%;
  overflow-wrap: anywhere;
  line-height: 1.1;
}
.ring span,
.label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ring span {
  max-width: 70%;
  color: var(--muted);
  font-size: 12px;
  margin-top: 4px;
}
.ranking {
  max-height: 185px;
  overflow: auto;
  scrollbar-width: thin;
}
.row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 40% minmax(3ch, auto);
  align-items: center;
  gap: 10px;
  height: 37px;
  font-size: 13px;
}
.row b {
  text-align: right;
}
.label:before,
.legend > *:before {
  content: '';
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--tone);
  margin-right: 6px;
}
.track,
.strip {
  display: flex;
  background: var(--line);
  border-radius: 12px;
  overflow: hidden;
  height: 7px;
}
i {
  background: var(--tone);
  border-radius: inherit;
}
.summary {
  --card-color: #3dc7ad;
  --tone: #527cf5;
  display: flex;
  flex-direction: column;
  justify-content: center;
}
.summary h2 b {
  margin-left: 6px;
  color: var(--blue);
  font-size: 22px;
}
.strip {
  height: 10px;
  margin: 12px 0 9px;
}
.legend {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 5px;
  color: var(--muted);
  font-size: 12px;
}
.legend b {
  font-size: 14px;
  margin-left: 3px;
}
.legend:nth-child(3) {
  border-bottom: 1px solid var(--line);
  padding-bottom: 16px;
  margin-bottom: 14px;
}
.legend:nth-child(3) span + span {
  --tone: var(--line);
}
@media (max-width: 820px) {
  .distribution {
    min-height: 135px;
  }
  .ring {
    max-width: 150px;
  }
}
@media (max-width: 520px) {
  .row {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 3px 8px;
    align-content: center;
  }
  .track {
    grid-row: 2;
    grid-column: 1/-1;
    height: 4px;
  }
  .ring span {
    font-size: 11px;
  }
}
</style>
