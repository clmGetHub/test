<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { useTodosStore, type FilterMode } from '@/stores/todos'
import type { Todo } from '@/types'
import { validateTitle } from '@/validation'

const store = useTodosStore()
const { todos, loadState, loadError, deletingIds, updatingIds, filterMode, keyword } =
  storeToRefs(store)

const title = ref('')
const submitting = ref(false)
// 校验提示和提交失败提示分开：只有前者表示输入本身不合法
const validationError = ref<string | null>(null)
const submitError = ref<string | null>(null)
const formError = computed(() => validationError.value ?? submitError.value)
// 操作失败的提示，展示在列表下方
const actionError = ref<string | null>(null)

// 编辑态：同一时刻只编辑一条；保存时以输入框内容为提交值
const editingId = ref<number | null>(null)
const editTitle = ref('')
const editError = ref<string | null>(null)

const FILTERS: { value: FilterMode; label: string }[] = [
  { value: 'all', label: '全部' },
  { value: 'active', label: '未完成' },
  { value: 'completed', label: '已完成' },
]

/** 纯前端过滤：档位 + 关键字（不分大小写），不发网络请求 */
const visibleTodos = computed(() => {
  const mode = filterMode.value
  const q = keyword.value.trim().toLocaleLowerCase()
  return todos.value.filter((todo) => {
    if (mode === 'active' && todo.completed) return false
    if (mode === 'completed' && !todo.completed) return false
    return q === '' || todo.title.toLocaleLowerCase().includes(q)
  })
})

const emptyMessage = computed(() => {
  if (todos.value.length === 0) return '暂无待办'
  if (keyword.value.trim() !== '') return '没有匹配的待办'
  if (filterMode.value === 'active') return '没有未完成的待办'
  return '没有已完成的待办'
})

onMounted(() => {
  void store.load()
})

function clearMessages() {
  validationError.value = null
  submitError.value = null
}

async function onDelete(todo: Todo) {
  if (deletingIds.value.has(todo.id)) return
  if (editingId.value === todo.id) cancelEdit()

  actionError.value = null
  try {
    await store.remove(todo.id)
  } catch (e) {
    // 失败时列表保持不变
    actionError.value = getErrorMessage(e)
  }
}

async function onToggle(todo: Todo) {
  if (updatingIds.value.has(todo.id)) return

  actionError.value = null
  const requested = !todo.completed
  try {
    // 乐观更新：立即反馈，失败时回滚
    todo.completed = requested
    await store.update(todo.id, { completed: requested })
  } catch (e) {
    todo.completed = !requested
    actionError.value = getErrorMessage(e)
  }
}

function startEdit(todo: Todo) {
  editingId.value = todo.id
  editTitle.value = todo.title
  editError.value = null
}

function cancelEdit() {
  editingId.value = null
  editTitle.value = ''
  editError.value = null
}

async function saveEdit(todo: Todo) {
  const result = validateTitle(editTitle.value)
  if (!result.ok) {
    // 校验失败不保存，保留输入内容
    editError.value = result.message
    return
  }

  editError.value = null
  try {
    await store.update(todo.id, { title: result.title })
    cancelEdit()
  } catch (e) {
    // 保存失败：保留编辑态和输入内容
    editError.value = getErrorMessage(e)
  }
}

function onEditKeydown(event: KeyboardEvent, todo: Todo) {
  if (event.key === 'Escape') {
    event.preventDefault()
    cancelEdit()
  } else if (event.key === 'Enter' && !event.isComposing && event.keyCode !== 229) {
    event.preventDefault()
    void saveEdit(todo)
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

// 按钮点击走这里。输入法占用回车后紧跟的隐式提交不是用户想提交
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

    <div class="toolbar">
      <div class="filters" role="group" aria-label="按完成状态筛选">
        <button
          v-for="filter in FILTERS"
          :key="filter.value"
          class="filter-button"
          type="button"
          :class="{ active: filterMode === filter.value }"
          :aria-pressed="filterMode === filter.value"
          @click="filterMode = filter.value"
        >
          {{ filter.label }}
        </button>
      </div>
      <label class="search">
        <span class="sr-only">搜索待办</span>
        <input
          v-model="keyword"
          class="keyword-input"
          type="search"
          placeholder="搜索待办…"
          aria-label="搜索待办"
        />
      </label>
    </div>

    <p v-if="visibleTodos.length === 0" class="empty">{{ emptyMessage }}</p>
    <template v-else>
      <ul class="todo-list">
        <li
          v-for="todo in visibleTodos"
          :key="todo.id"
          class="todo-item"
          :class="{ completed: todo.completed }"
        >
          <label class="toggle">
            <input
              class="toggle-input"
              type="checkbox"
              :checked="todo.completed"
              :disabled="updatingIds.has(todo.id)"
              :aria-label="`${todo.completed ? '标记为未完成' : '标记为已完成'}：${todo.title}`"
              @change="onToggle(todo)"
            />
            <span class="toggle-box" aria-hidden="true"></span>
          </label>

          <div class="todo-body">
            <template v-if="editingId === todo.id">
              <input
                v-model="editTitle"
                class="edit-input"
                type="text"
                :aria-label="`编辑待办：${todo.title}`"
                :aria-invalid="editError ? 'true' : undefined"
                @keydown="onEditKeydown($event, todo)"
              />
              <div class="edit-actions">
                <button
                  class="icon-button primary"
                  type="button"
                  :disabled="updatingIds.has(todo.id)"
                  @click="saveEdit(todo)"
                >
                  保存
                </button>
                <button class="icon-button" type="button" @click="cancelEdit">取消</button>
              </div>
              <p v-if="editError" class="message message-error" role="alert">{{ editError }}</p>
            </template>
            <template v-else>
              <p class="todo-title">{{ todo.title }}</p>
              <time class="todo-time" :datetime="todo.createdAt">{{ todo.createdAt }}</time>
            </template>
          </div>

          <div class="item-actions">
            <button
              v-if="editingId !== todo.id"
              class="delete-button edit-trigger"
              type="button"
              :aria-label="`编辑待办：${todo.title}`"
              :disabled="updatingIds.has(todo.id)"
              @click="startEdit(todo)"
            >
              编辑
            </button>
            <button
              class="delete-button"
              type="button"
              :aria-label="`删除待办：${todo.title}`"
              :disabled="deletingIds.has(todo.id)"
              @click="onDelete(todo)"
            >
              删除
            </button>
          </div>
        </li>
      </ul>
      <p v-if="actionError" class="message message-error" role="alert">{{ actionError }}</p>
    </template>
  </template>
</template>

<style scoped>
/* 科技感主题下的主标题：青色渐变文字 + 装饰线 */
.heading {
  margin-bottom: 20px;
  font-size: 24px;
  letter-spacing: 0.06em;
  background: linear-gradient(100deg, #e6f1ff, var(--color-primary));
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.heading::after {
  content: '';
  display: block;
  width: 56px;
  height: 2px;
  margin-top: 10px;
  border-radius: 2px;
  background: linear-gradient(90deg, var(--color-primary), transparent);
}

.add-form {
  margin-bottom: 16px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: linear-gradient(160deg, rgb(20 32 58 / 92%), rgb(14 22 40 / 92%));
  box-shadow: var(--shadow);
}

.add-label {
  display: block;
  margin-bottom: 8px;
  /* 等宽字体 + 字距做几何感点缀 */
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 12px;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: var(--color-text-secondary);
}

.add-row {
  display: flex;
  gap: 8px;
}

.add-input,
.edit-input,
.keyword-input {
  flex: 1 1 auto;
  /* 允许输入框随容器收窄，360px 下不撑出横向滚动 */
  min-width: 0;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: rgb(7 13 27 / 70%);
  color: var(--color-text);
  /* 不小于 16px，避免移动端浏览器聚焦时自动放大页面 */
  font-size: 16px;
  transition:
    border-color 0.15s,
    box-shadow 0.15s;
}

.add-input::placeholder,
.edit-input::placeholder,
.keyword-input::placeholder {
  color: var(--color-text-secondary);
}

.add-input:hover,
.edit-input:hover,
.keyword-input:hover {
  border-color: #37517f;
}

.add-input:focus-visible,
.edit-input:focus-visible,
.keyword-input:focus-visible {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px var(--color-glow);
}

.add-input[aria-invalid='true'],
.edit-input[aria-invalid='true'] {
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

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.filters {
  display: flex;
  gap: 4px;
  padding: 3px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: rgb(7 13 27 / 60%);
}

.filter-button {
  padding: 4px 10px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 13px;
  transition:
    background-color 0.15s,
    color 0.15s;
}

.filter-button:hover {
  color: var(--color-text);
}

.filter-button.active {
  border-color: var(--color-primary);
  background: rgb(34 211 238 / 12%);
  color: var(--color-primary);
  font-weight: 600;
}

.filter-button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 1px;
}

.keyword-input {
  width: 170px;
  padding: 7px 10px;
  font-size: 16px;
}

/* 仅供屏幕阅读器使用，视觉上隐藏但保留可访问性 */
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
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
  padding: 32px 16px;
  border: 1px dashed var(--color-border);
  border-radius: var(--radius);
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
  /* 左侧一条青色细线，作为卡片质感点缀 */
  border: 1px solid var(--color-border);
  border-left: 2px solid var(--color-primary);
  border-radius: var(--radius);
  background: linear-gradient(120deg, rgb(20 32 58 / 88%), rgb(14 22 40 / 88%));
  box-shadow: var(--shadow);
  transition:
    border-color 0.2s,
    box-shadow 0.2s,
    transform 0.2s,
    opacity 0.2s;
  animation: item-enter 0.24s ease-out both;
}

.todo-item:hover {
  border-color: #37517f;
  border-left-color: var(--color-primary);
  box-shadow: 0 4px 20px var(--color-glow);
  transform: translateY(-1px);
}

.todo-item.completed {
  border-left-color: #3a4a66;
  opacity: 0.68;
}

.todo-body {
  flex: 1 1 auto;
  min-width: 0;
}

/* 自定义勾选控件：科技感方框 + 青色勾 */
.toggle {
  position: relative;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  margin-top: 1px;
  cursor: pointer;
}

.toggle input {
  position: absolute;
  width: 100%;
  height: 100%;
  margin: 0;
  opacity: 0;
  cursor: pointer;
}

.toggle-box {
  display: inline-flex;
  width: 20px;
  height: 20px;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--color-primary);
  border-radius: 5px;
  background: rgb(7 13 27 / 60%);
  color: var(--color-on-primary);
  font-size: 13px;
  line-height: 1;
  transition:
    background-color 0.15s,
    box-shadow 0.15s;
}

.toggle input:checked + .toggle-box {
  background: var(--color-primary);
}

.toggle input:focus-visible + .toggle-box {
  box-shadow: 0 0 0 3px var(--color-glow);
}

.toggle input:disabled + .toggle-box {
  cursor: not-allowed;
  opacity: 0.6;
}

.todo-title {
  overflow-wrap: anywhere;
}

.completed .todo-title {
  color: var(--color-text-secondary);
  text-decoration: line-through;
}

.edit-input {
  padding: 6px 10px;
  font-size: 16px;
}

.edit-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 4px;
}

.icon-button {
  padding: 4px 8px;
  border: 1px solid var(--color-border);
  border-radius: 7px;
  background: rgb(7 13 27 / 50%);
  color: var(--color-text-secondary);
  font-size: 12px;
  transition:
    border-color 0.15s,
    color 0.15s;
}

.icon-button:hover:not(:disabled) {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.icon-button.primary {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.icon-button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 1px;
}

.icon-button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.item-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 4px;
}

.delete-button {
  padding: 4px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: rgb(7 13 27 / 50%);
  color: var(--color-text-secondary);
  font-size: 13px;
  transition:
    border-color 0.15s,
    color 0.15s,
    background-color 0.15s;
}

.delete-button:hover:not(:disabled) {
  border-color: var(--color-danger);
  background: rgb(255 139 158 / 10%);
  color: var(--color-danger);
}

.delete-button:focus-visible {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: 0 0 0 3px var(--color-glow);
}

.delete-button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}

.todo-time {
  display: block;
  margin-top: 4px;
  color: var(--color-text-secondary);
  /* 时间用等宽字体呼应科技感点缀 */
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 12px;
  overflow-wrap: anywhere;
}

@keyframes item-enter {
  from {
    opacity: 0;
    transform: translateY(-6px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .todo-item {
    animation: none;
  }

  .todo-item,
  .delete-button,
  .add-input {
    transition: none;
  }
}
</style>
