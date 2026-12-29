import { t } from '../i18n'
export function downloadJson(data: unknown, scope: string) {
  const file = new Blob([JSON.stringify(data)], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = 'housekeeper-' + scope + '-' + new Date().toLocaleDateString('sv-SE') + '.json'
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  return file.size
}

export async function readJson(file: File) {
  if (file.size > 5 * 1024 * 1024) throw new Error(t('导入文件不能超过 5 MB。'))
  let data
  try {
    data = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()))
  } catch {
    throw new Error(t('无法读取文件，请选择 UTF-8 编码的 JSON 文件。'))
  }
  return data
}
