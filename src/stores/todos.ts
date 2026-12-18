import { ref } from 'vue'
import { defineStore } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { createTodo, fetchTodos } from '@/api/todos'
import type { Todo } from '@/types'

/** loading：加载中；ready：加载成功；error：加载失败 */
export type LoadState = 'loading' | 'ready' | 'error'

export const useTodosStore = defineStore('todos', () => {
  const todos = ref<Todo[]>([])
  const loadState = ref<LoadState>('loading')
  const loadError = ref<string | null>(null)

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

  return { todos, loadState, loadError, load, add }
})
