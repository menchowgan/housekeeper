export const furnitureStyles = {
  SOFA: { name: '沙发', width: 180, height: 86, color: '#98b5ba' },
  BED: { name: '双人床', width: 154, height: 186, color: '#acc4da' },
  DINING: { name: '餐桌椅', width: 168, height: 146, color: '#e2b989' },
  DESK: { name: '书桌', width: 144, height: 100, color: '#d8b78e' },
  CABINET: { name: '衣柜', width: 150, height: 60, color: '#c69d7d' },
  COFFEE: { name: '茶几', width: 102, height: 62, color: '#e1c4a0' },
  PLANT: { name: '绿植', width: 66, height: 66, color: '#65a58a' },
  LAMP: { name: '落地灯', width: 48, height: 48, color: '#f6cd78' },
} as const
export type FurnitureStyle = keyof typeof furnitureStyles
