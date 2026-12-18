// 待办内容的客户端校验。《接口契约.md》第 3 节：
// title 去除首尾空白后长度 1–200，长度按 Unicode 码点计数。
export const TITLE_MAX_LENGTH = 200

export type TitleValidation = { ok: true; title: string } | { ok: false; message: string }

export function validateTitle(input: string): TitleValidation {
  const title = input.trim()

  if (title.length === 0) {
    return { ok: false, message: '请输入待办内容，内容不能为空或只有空白' }
  }

  const length = [...title].length
  if (length > TITLE_MAX_LENGTH) {
    return {
      ok: false,
      message: `待办内容不能超过 ${TITLE_MAX_LENGTH} 个字符，当前 ${length} 个`,
    }
  }

  return { ok: true, title }
}

/** 详情校验。《接口契约.md》第 1、3 节：可为空；非空时去除首尾空白后 1–2000 码点 */
export const BODY_MAX_LENGTH = 2000

export type BodyValidation = { ok: true; body: string | null } | { ok: false; message: string }

export function validateBody(input: string): BodyValidation {
  const body = input.trim()
  if (body === '') return { ok: true, body: null }

  const length = [...body].length
  if (length > BODY_MAX_LENGTH) {
    return {
      ok: false,
      message: `详情不能超过 ${BODY_MAX_LENGTH} 个字符，当前 ${length} 个`,
    }
  }

  return { ok: true, body }
}
