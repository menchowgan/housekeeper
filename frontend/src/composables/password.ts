export const passwordHint = '密码须为 8 至 128 个字符，并包含大写字母、小写字母、数字和特殊字符' as const

export function strongPassword(value: string) {
  return (
    value.length >= 8 &&
    value.length <= 128 &&
    /[A-Z]/.test(value) &&
    /[a-z]/.test(value) &&
    /[0-9]/.test(value) &&
    /[^A-Za-z0-9]/.test(value)
  )
}
