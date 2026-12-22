import { shallowRef, ref } from 'vue'
import type { Plan } from '../api/floorPlan'
// Snapshots share the immutable image string and unchanged shapes.
export function usePlanHistory() {
  const draft = shallowRef<Plan>()
  const selected = ref(-1)
  const past = ref<number>(0),
    future = ref<number>(0)
  let history: Plan[] = []
  function begin(plan?: Plan) {
    history = plan ? [plan] : []
    draft.value = plan
    selected.value = -1
    past.value = 0
    future.value = 0
  }
  function change(patch: Partial<Plan>) {
    if (!draft.value) return
    history = history.slice(0, past.value + 1)
    draft.value = { ...draft.value, ...patch }
    history.push(draft.value)
    if (history.length > 51) history.shift()
    past.value = history.length - 1
    future.value = 0
  }
  function step(n: number) {
    const i = past.value + n
    if (!history[i]) return
    draft.value = history[i]
    selected.value = -1
    past.value = i
    future.value = history.length - 1 - i
  }
  return { draft, selected, past, future, begin, change, step }
}
