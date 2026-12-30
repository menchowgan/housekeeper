import type { InjectionKey } from 'vue'

export interface SpaceQuestion {
  kind: 'room' | 'furniture'
  id: number
  label: string
  question: string
}
export const askAboutSpace: InjectionKey<(place: SpaceQuestion) => boolean> =
  Symbol('askAboutSpace')
