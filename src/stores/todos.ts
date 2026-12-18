import { ref } from 'vue'
import { defineStore } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { createTodo, deleteTodo, fetchTodos, patchTodo } from '@/api/todos'
import type { Todo } from '@/types'

/** loading：加载中；ready：加载成功；error：加载失败 */
export type LoadState = 'loading' | 'ready' | 'error'

/** 列表筛选档位（纯前端过滤，不发请求） */
export type FilterMode = 'all' | 'active' | 'completed'

export const useTodosStore = defineStore('todos', () => {
  const todos = ref<Todo[]>([])
  const loadState = ref<LoadState>('loading')
  const loadError = ref<string | null>(null)
  /** 正在删除的条目 id，用于禁用对应按钮、防止重复提交 */
  const deletingIds = ref<Set<number>>(new Set())
  /** 正在更新（勾选/编辑保存）的条目 id */
  const updatingIds = ref<Set<number>>(new Set())
  /** 筛选档位与关键字（纯前端过滤） */
  const filterMode = ref<FilterMode>('all')
  const keyword = ref('')

  /** 每个条目本次更新的序号；只用于同步判断，不需响应式 */
  const updateSeq = new Map<number, number>()

  async function load() {
    loadState.value = 'loading'
    loadError.value = null
    try {
      // 顺序即接口返回顺序（契约第 2 节：id 降序），前端不排序
      todos.value = await fetchTodos()
      loadState.value = 'ready'
    } catch (e) {
      todos.value = []
      loadError.value = getErrorMessage(e)
      loadState.value = 'error'
    }
  }

  /** 新增成功时把条目插到列表最上面；失败时抛出异常，列表不变 */
  async function add(title: string, body: string | null): Promise<Todo> {
    const todo = await createTodo(title, body)
    todos.value.unshift(todo)
    return todo
  }

  /** 删除成功（204）后立即从列表移除；失败时抛出异常，列表不变 */
  async function remove(id: number): Promise<void> {
    if (deletingIds.value.has(id)) return
    deletingIds.value.add(id)
    try {
      await deleteTodo(id)
      todos.value = todos.value.filter((todo) => todo.id !== id)
    } finally {
      deletingIds.value.delete(id)
    }
  }

  /**
   * 更新条目（PATCH）：成功后用服务端返回的完整 Todo 替换该条；失败时抛出异常，列表不变。
   * 快速连点同一勾选框时，只有最后一次发出的请求的结果会被应用（乱序保护）。
   */
  async function update(
    id: number,
    body: { title?: string; body?: string | null; completed?: boolean },
  ): Promise<void> {
    if (updatingIds.value.has(id)) return
    updatingIds.value.add(id)
    const seq = (updateSeq.get(id) ?? 0) + 1
    updateSeq.set(id, seq)

    try {
      const updated = await patchTodo(id, body)
      if (updateSeq.get(id) !== seq) return // 已有更新的请求发出，丢弃这个旧响应
      const index = todos.value.findIndex((todo) => todo.id === id)
      if (index !== -1) {
        todos.value[index] = updated
      }
    } finally {
      if (updateSeq.get(id) === seq) updateSeq.delete(id)
      updatingIds.value.delete(id)
    }
  }

  return {
    todos,
    loadState,
    loadError,
    deletingIds,
    updatingIds,
    filterMode,
    keyword,
    load,
    add,
    remove,
    update,
  }
})
