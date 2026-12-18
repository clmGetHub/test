import { ApiError, http } from '@/api/client'
import type { Todo } from '@/types'

// 《接口契约.md》第 2、3、4、5 节：接口都在 /api 下，client 的 baseURL 已经是 /api，这里只写相对路径。
const TODOS_PATH = '/todos'

/**
 * 成功响应体不是契约规定的结构时使用。
 * 它不是契约里的 error.code，而是前端自己的取值。
 */
export const INVALID_RESPONSE = 'INVALID_RESPONSE'

/** 只接受契约规定的成功状态码，其余状态码一律按失败处理 */
function onlyStatus(expected: number) {
  return (status: number) => status === expected
}

// 契约第 1 节：只校验列出的五个字段，契约未列出的字段一律不读
function isTodo(value: unknown): value is Todo {
  if (typeof value !== 'object' || value === null) return false
  const record = value as Record<string, unknown>
  return (
    typeof record.id === 'number' &&
    Number.isInteger(record.id) &&
    record.id >= 1 &&
    typeof record.title === 'string' &&
    (record.body === null || typeof record.body === 'string') &&
    typeof record.completed === 'boolean' &&
    typeof record.createdAt === 'string'
  )
}

/** GET /api/todos — 成功（200）返回 Todo 数组，顺序即接口返回顺序（id 降序，最新在前）。 */
export async function fetchTodos(): Promise<Todo[]> {
  const body = await http.get<unknown>(TODOS_PATH, { validateStatus: onlyStatus(200) })

  // 契约第 2 节：无数据时返回空数组，不得返回 null 或省略响应体
  if (!Array.isArray(body) || !body.every(isTodo)) {
    throw new ApiError('列表接口返回的数据不符合接口契约', null, INVALID_RESPONSE)
  }

  return body
}

/** POST /api/todos — 成功（201）返回新建的 Todo。title 和 body 都传去除首尾空白后的值；body 为空时传 null。 */
export async function createTodo(title: string, body: string | null): Promise<Todo> {
  const data = await http.post<unknown>(
    TODOS_PATH,
    { title, body },
    { validateStatus: onlyStatus(201) },
  )

  if (!isTodo(data)) {
    throw new ApiError('新增接口返回的数据不符合接口契约', null, INVALID_RESPONSE)
  }

  return data
}

/**
 * DELETE /api/todos/{id} — 成功（204）无响应体。
 * id 非正整数时按契约第 4 节直接视为待办不存在，不发请求。
 */
export async function deleteTodo(id: number): Promise<void> {
  if (!Number.isInteger(id) || id < 1) {
    throw new ApiError('该待办不存在或已被删除', null, 'TODO_NOT_FOUND')
  }

  // 契约第 4 节：前端不依赖响应体，204 即成功
  await http.delete<null>(`${TODOS_PATH}/${id}`, { validateStatus: onlyStatus(204) })
}

/**
 * PATCH /api/todos/{id} — 成功（200）返回更新后的完整 Todo。
 * body 至少包含 title、body、completed 之一（契约第 5 节），由调用方保证。
 */
export async function patchTodo(
  id: number,
  body: { title?: string; body?: string | null; completed?: boolean },
): Promise<Todo> {
  if (!Number.isInteger(id) || id < 1) {
    throw new ApiError('该待办不存在或已被删除', null, 'TODO_NOT_FOUND')
  }

  const data = await http.patch<unknown>(`${TODOS_PATH}/${id}`, body, {
    validateStatus: onlyStatus(200),
  })

  if (!isTodo(data)) {
    throw new ApiError('更新接口返回的数据不符合接口契约', null, INVALID_RESPONSE)
  }

  return data
}
