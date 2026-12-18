<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { useTodosStore } from '@/stores/todos'
import type { Todo } from '@/types'
import { validateTitle } from '@/validation'

const store = useTodosStore()
const { todos, loadState, loadError, deletingIds } = storeToRefs(store)

const title = ref('')
const submitting = ref(false)
// 校验提示和提交失败提示分开：只有前者表示输入本身不合法
const validationError = ref<string | null>(null)
const submitError = ref<string | null>(null)
const formError = computed(() => validationError.value ?? submitError.value)
// 删除失败的提示，展示在列表下方
const deleteError = ref<string | null>(null)

onMounted(() => {
  void store.load()
})

function clearMessages() {
  validationError.value = null
  submitError.value = null
}

async function onDelete(todo: Todo) {
  if (deletingIds.value.has(todo.id)) return

  // 上一次删除的提示在新操作开始时清掉
  deleteError.value = null
  try {
    await store.remove(todo.id)
  } catch (e) {
    // 失败时列表保持不变
    deleteError.value = getErrorMessage(e)
  }
}

async function onSubmit() {
  // 提交期间忽略重复提交
  if (submitting.value) return

  const result = validateTitle(title.value)
  if (!result.ok) {
    validationError.value = result.message
    return
  }

  clearMessages()
  submitting.value = true
  try {
    await store.add(result.title)
    title.value = ''
  } catch (e) {
    // 失败时列表不新增，输入框内容保留
    submitError.value = getErrorMessage(e)
  } finally {
    submitting.value = false
  }
}

// 中文输入法选词时按回车只是确认候选词，不应提交表单
let composing = false
// 有的浏览器在输入法占用回车之后仍会触发一次隐式提交，这个标记用来忽略那一次
let ignoreImplicitSubmit = false

function onCompositionStart() {
  composing = true
}

function onCompositionEnd() {
  composing = false
}

// 失焦时输入法可能不触发 compositionend，这里兜底复位，避免之后的按钮点击被一直忽略
function onBlur() {
  composing = false
}

function onKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter') return

  // 不干预输入法对这次回车的处理
  if (event.isComposing || event.keyCode === 229 || composing) {
    ignoreImplicitSubmit = true
    setTimeout(() => {
      ignoreImplicitSubmit = false
    }, 0)
    return
  }

  // 阻止浏览器自己的隐式提交，提交只由这里和按钮点击触发，保证一次提交只发一个请求
  event.preventDefault()
  void onSubmit()
}

// 按钮点击走这里。输入法占用回车后浏览器紧跟的隐式提交不是用户想提交
function onFormSubmit() {
  if (ignoreImplicitSubmit) return
  void onSubmit()
}
</script>

<template>
  <h1 class="heading">待办清单</h1>

  <p v-if="loadState === 'loading'" class="status">加载中…</p>

  <div v-else-if="loadState === 'error'" class="load-error" role="alert">
    <p class="message message-error">{{ loadError }}</p>
    <button class="btn retry-button" type="button" @click="store.load()">重试</button>
  </div>

  <template v-else>
    <form class="add-form" novalidate @submit.prevent="onFormSubmit">
      <label class="add-label" for="todo-title">待办内容</label>
      <div class="add-row">
        <input
          id="todo-title"
          v-model="title"
          class="add-input"
          type="text"
          autocomplete="off"
          :readonly="submitting"
          :aria-invalid="validationError ? 'true' : undefined"
          :aria-describedby="formError ? 'todo-form-error' : undefined"
          @input="clearMessages"
          @keydown="onKeydown"
          @blur="onBlur"
          @compositionstart="onCompositionStart"
          @compositionend="onCompositionEnd"
        />
        <button class="btn btn-primary add-button" type="submit" :disabled="submitting">
          {{ submitting ? '提交中…' : '添加' }}
        </button>
      </div>
      <p v-if="formError" id="todo-form-error" class="message message-error" role="alert">
        {{ formError }}
      </p>
    </form>

    <p v-if="todos.length === 0" class="empty">暂无待办</p>
    <template v-else>
      <ul class="todo-list">
        <li v-for="todo in todos" :key="todo.id" class="todo-item">
          <div class="todo-body">
            <p class="todo-title">{{ todo.title }}</p>
            <time class="todo-time" :datetime="todo.createdAt">{{ todo.createdAt }}</time>
          </div>
          <button
            class="delete-button"
            type="button"
            :aria-label="`删除待办：${todo.title}`"
            :disabled="deletingIds.has(todo.id)"
            @click="onDelete(todo)"
          >
            删除
          </button>
        </li>
      </ul>
      <p v-if="deleteError" class="message message-error" role="alert">{{ deleteError }}</p>
    </template>
  </template>
</template>

<style scoped>
.heading {
  margin-bottom: 16px;
  font-size: 24px;
}

.add-form {
  margin-bottom: 20px;
}

.add-label {
  display: block;
  margin-bottom: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.add-row {
  display: flex;
  gap: 8px;
}

.add-input {
  flex: 1 1 auto;
  /* 允许输入框随容器收窄，360px 下不撑出横向滚动 */
  min-width: 0;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  color: var(--color-text);
  /* 不小于 16px，避免移动端浏览器聚焦时自动放大页面 */
  font-size: 16px;
}

.add-input:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.add-input[aria-invalid='true'] {
  border-color: var(--color-danger);
}

.add-input:read-only {
  cursor: not-allowed;
  opacity: 0.6;
}

.add-button {
  flex: 0 0 auto;
  white-space: nowrap;
}

.message {
  margin-top: 8px;
  font-size: 13px;
}

.message-error {
  color: var(--color-danger);
}

.status,
.empty {
  padding: 24px 0;
  color: var(--color-text-secondary);
  text-align: center;
}

.retry-button {
  margin-top: 8px;
}

.todo-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.todo-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
}

.todo-body {
  flex: 1 1 auto;
  min-width: 0;
}

.delete-button {
  flex: 0 0 auto;
  padding: 4px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  color: var(--color-text-secondary);
  font-size: 13px;
}

.delete-button:hover {
  border-color: var(--color-danger);
  color: var(--color-danger);
}

.delete-button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.delete-button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.todo-title {
  /* 200 个连续字符也不能撑出横向滚动 */
  overflow-wrap: anywhere;
}

.todo-time {
  display: block;
  margin-top: 4px;
  color: var(--color-text-secondary);
  font-size: 12px;
  overflow-wrap: anywhere;
}
</style>
