import { ApiError, NETWORK_ERROR } from '@/api/client'
import { INVALID_RESPONSE } from '@/api/todos'

/**
 * 错误提示文案。程序判断只依据契约第 5 节的 error.code，
 * 不读取 error.message，也不依据 HTTP 状态码。
 */
const MESSAGES: Record<string, string> = {
  INVALID_JSON: '请求格式不正确，请重试',
  INVALID_TITLE: '待办内容不符合要求：去除首尾空白后需为 1–200 个字符',
  INVALID_BODY: '详情内容不符合要求：去除首尾空白后需为 1–2000 个字符',
  EMPTY_PATCH: '没有需要更新的内容',
  NOT_FOUND: '请求的接口不存在',
  TODO_NOT_FOUND: '该待办不存在或已被删除',
  INTERNAL_ERROR: '服务器内部错误，请稍后重试',
  // 以下两个是前端自己的错误码，不在契约里
  [NETWORK_ERROR]: '网络异常，请检查网络后重试',
  [INVALID_RESPONSE]: '服务器返回的数据格式不正确',
}

const FALLBACK = '请求失败，请稍后重试'

/** 把任意异常转成可以展示给用户的提示 */
export function getErrorMessage(error: unknown): string {
  if (!(error instanceof ApiError) || error.code === null) {
    return FALLBACK
  }
  return MESSAGES[error.code] ?? FALLBACK
}
