import { ref, computed, watch, onScopeDispose } from 'vue'
import { request } from '../api/client'
import { stockRevision, type Item } from '../stores/house'
import { t } from '../i18n'

interface StockPage {
  page: number
  records: number
  quantity: number
  rows: Item[]
}
export function useStockPage(query: () => string | null, size = ref(30)) {
  const page = ref(1)
  const rows = ref<Item[]>([])
  const records = ref(0)
  const quantity = ref(0)
  const pages = computed(() => Math.ceil(records.value / size.value))
  const busy = ref(false)
  const error = ref('')
  const retry = ref(0)
  let generation = 0
  let timer: ReturnType<typeof setTimeout>
  const params = computed(query)
  watch([params, size], () => (page.value = 1), { flush: 'sync' })
  watch(
    [params, page, size, stockRevision, retry],
    ([filter, number, pageSize], old) => {
      clearTimeout(timer)
      const token = ++generation
      error.value = ''
      rows.value = []
      busy.value = filter != null
      if (filter == null) return
      timer = setTimeout(
        async () => {
          try {
            const data = await request<StockPage>(
              '/items/page?page=' + number + '&size=' + pageSize + '&' + filter,
            )
            if (generation !== token) return
            records.value = data.records
            quantity.value = data.quantity
            rows.value = data.rows
            page.value = data.page
          } catch (e) {
            if (generation === token)
              error.value = e instanceof Error ? e.message : t('无法连接服务，请重试')
          } finally {
            if (generation === token) busy.value = false
          }
        },
        old?.[0] && old[0] !== filter ? 200 : 0,
      )
    },
    { immediate: true },
  )
  onScopeDispose(() => {
    generation++
    clearTimeout(timer)
  })
  return { page, pages, rows, records, quantity, busy, error, refresh: () => retry.value++ }
}
