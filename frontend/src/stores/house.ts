import { t, type Message } from '../i18n'
import { ref, computed } from 'vue'
export type Box = [number, number, number, number]
export interface Item {
  id: number
  name: string
  room: number
  qty: number
  end: string
}
export interface Layout {
  rooms: (Box | null)[]
  halls: Box[]
  custom: boolean
}
export const user = ref('林小满')
export const settings = ref({
  key: '',
  context: 8192,
  temperature: 0.7,
  rounds: 10,
})
export const colors = ['#e2ecff', '#ffeed6', '#e0f5ed', '#efe9ff', '#fce5e7', '#e2f3fa']
export const rooms = ref<string[]>(['客厅', '厨房', '主卧', '次卧', '卫生间', '阳台'])
export const layout = ref<Layout>({
  rooms: [
    [218, 12, 244, 245],
    [12, 12, 206, 162],
    [462, 12, 206, 215],
    [12, 174, 206, 204],
    [462, 227, 206, 151],
    [218, 257, 244, 121],
  ],
  halls: [],
  custom: false,
})
const date = (d: number) => {
  let a = new Date()
  a.setDate(a.getDate() + d)
  return [
    a.getFullYear(),
    String(a.getMonth() + 1).padStart(2, '0'),
    String(a.getDate()).padStart(2, '0'),
  ].join('-')
}
export const days = (o: Item) =>
  o.end ? Math.round((Date.parse(o.end) - Date.parse(date(0))) / 86400000) : Infinity
const names = [
  '全脂鲜牛奶',
  '原味酸奶',
  '维生素 C 片',
  '全麦吐司',
  '保湿精华液',
  '橙汁',
  '低脂奶酪',
  '咖啡豆',
  '鸡蛋',
  '洗衣液',
  '防晒霜',
  '抽纸',
  '蓝牙音箱',
  '抱枕',
  '床单',
  '毛巾',
  '绿植',
  '书籍',
  '台灯',
  '收纳盒',
  '洗发水',
  '牙膏',
  '矿泉水',
  '浴巾',
  '茶杯',
  '充电线',
  '香薰',
  '面膜',
  '燕麦片',
  '饼干',
]

export const items = ref<Item[]>(
  names.map((name, i) => ({
    name,
    room: [
      1, 1, 0, 1, 2, 1, 1, 1, 1, 5, 2, 0, 0, 0, 2, 4, 5, 3, 3, 3, 4, 4, 0, 4, 0, 3, 2, 2, 1, 0,
    ][i],
    qty: [2, 4, 1, 1, 1, 2, 3, 1, 12][i] || (i % 6) + 1,
    end: i < 9 ? date([-1, 0, 2, 3, 5, 6, 7, 30, 12][i]) : i > 26 ? date(65 + i) : '',
    id: i,
  })),
)
let nextId = items.value.length
export function saveItem(item: Item) {
  if (item.id < 0) items.value.push({ ...item, id: nextId++ })
  else items.value = items.value.map((old) => (old.id === item.id ? { ...item } : old))
}
export const total = (list: Item[]) => list.reduce((sum, item) => sum + item.qty, 0)
export const roomTotal = (index: number) => total(items.value.filter((item) => item.room === index))
export const due = computed(() =>
  items.value.filter((item) => days(item) <= 7).sort((a, b) => days(a) - days(b)),
)

const seedRooms = rooms.value.slice()
export function roomName(i: number) {
  const name = rooms.value[i]
  return name === seedRooms[i] && name ? t(name as Message) : name
}
export function itemName(item: Item) {
  return names[item.id] === item.name ? t(item.name as Message) : item.name
}
