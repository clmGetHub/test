import { ref } from 'vue'
import { defineStore } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { createTodo, deleteTodo, fetchTodos } from '@/api/todos'
import type { Todo } from '@/types'

/** loading：加载中；ready：加载成功；error：加载失败 */
export type LoadState = 'loading' | 'ready' | 'error'

export const useTodosStore = defineStore('todos', () => {
  const todos = ref<Todo[]>([])
  const loadState = ref<LoadState>('loading')
  const loadError = ref<string | null>(null)
  /** 正在删除的条目 id，用于禁用对应按钮、防止重复提交 */
  const deletingIds = ref<Set<number>>(new Set())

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
  async function add(title: string): Promise<Todo> {
    const todo = await createTodo(title)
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

  return { todos, loadState, loadError, deletingIds, load, add, remove }
})
