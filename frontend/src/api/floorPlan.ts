import { request } from './client'
// The original database default represents an unpainted canvas on existing and new plans.
export const defaultCanvas = '#f8fafd'
export const canvasFill = (color: string) =>
  color.toLowerCase() === defaultCanvas ? 'transparent' : color
export const types = {
  ROOM: '房间',
  CORRIDOR: '走廊',
  DOOR: '门',
  WINDOW: '窗',
  WALL: '墙体',
  FURNITURE: '家具',
  TEXT: '文字',
} as const
export type Kind = keyof typeof types
export type Tool = Kind | 'SELECT' | 'POLYGON' | 'PERIMETER'
export const finishes = {
  TILE: '瓷砖',
  OAK: '浅橡木',
  WALNUT: '胡桃木',
  PARQUET: '拼花木地板',
  TERRAZZO: '水磨石',
} as const
export type FloorMaterial = keyof typeof finishes
export interface Shape {
  floorMaterial?: FloorMaterial | null
  furnitureStyle?: import('../components/floor-plan/furniture').FurnitureStyle | null
  quarterTurns?: number | null
  furnitureId?: number | null
  x: number
  y: number
  width: number
  height: number
  elementType: Kind
  roomId: number | null
  fillColor: string
  borderColor: string
  label: string
  points: string | null
}
export interface Summary {
  id: number
  name: string
  description: string | null
  isDefault: boolean
  version: number
}
export interface Plan extends Summary {
  canvasWidth: number
  canvasHeight: number
  backgroundColor: string
  backgroundImage: string | null
  elements: Shape[]
}
const url = '/floor-plans'
export const plans = {
  list: () => request<Summary[]>(url),
  current: () => request<Plan | undefined>(url + '/default'),
  get: (id: number) => request<Plan>(url + '/' + id),
  create: (name: string, description: string) => request<Plan>(url, 'POST', { name, description }),
  update: (p: Summary) =>
    request<Plan>(url + '/' + p.id, 'PUT', {
      name: p.name,
      description: p.description,
      isDefault: p.isDefault,
      version: p.version,
    }),
  remove: (p: Summary) => request(url + '/' + p.id + '?version=' + p.version, 'DELETE'),
  save: ({
    id,
    version,
    canvasWidth,
    canvasHeight,
    backgroundColor,
    backgroundImage,
    elements,
  }: Plan) =>
    request<Plan>(url + '/' + id + '/layout', 'PUT', {
      version,
      canvasWidth,
      canvasHeight,
      backgroundColor,
      backgroundImage,
      elements,
    }),
}
