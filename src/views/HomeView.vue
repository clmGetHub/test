<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { storeToRefs } from 'pinia'

import { getErrorMessage } from '@/api/errors'
import { useTodosStore, type FilterMode } from '@/stores/todos'
import type { Todo } from '@/types'
import { validateBody, validateTitle } from '@/validation'

const store = useTodosStore()
const { todos, loadState, loadError, deletingIds, updatingIds, filterMode, keyword } =
  storeToRefs(store)

const title = ref('')
const body = ref('')
const submitting = ref(false)
const validationError = ref<string | null>(null)
const submitError = ref<string | null>(null)
const formError = computed(() => validationError.value ?? submitError.value)
const actionError = ref<string | null>(null)

// 编辑态：同一时刻只编辑一条
const editingId = ref<number | null>(null)
const editTitle = ref('')
const editBody = ref('')
const editError = ref<string | null>(null)

// 详情折叠：记录已展开的条目 id
const expanded = reactive(new Set<number>())
// 详情较长（按字符数粗判）时才显示展开/收起入口
const BODY_COLLAPSE_THRESHOLD = 120
const isLongBody = (text: string) => [...text].length > BODY_COLLAPSE_THRESHOLD

const FILTERS: { value: FilterMode; label: string }[] = [
  { value: 'all', label: '全部' },
  { value: 'active', label: '未完成' },
  { value: 'completed', label: '已完成' },
]

/** 纯前端过滤：档位 + 关键字（标题或详情，不分大小写），不发网络请求 */
const visibleTodos = computed(() => {
  const mode = filterMode.value
  const q = keyword.value.trim().toLocaleLowerCase()
  return todos.value.filter((todo) => {
    if (mode === 'active' && todo.completed) return false
    if (mode === 'completed' && !todo.completed) return false
    if (q === '') return true
    return (
      todo.title.toLocaleLowerCase().includes(q) ||
      (todo.body?.toLocaleLowerCase().includes(q) ?? false)
    )
  })
})

const doneCount = computed(() => todos.value.filter((todo) => todo.completed).length)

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

function toggleExpand(id: number) {
  if (expanded.has(id)) expanded.delete(id)
  else expanded.add(id)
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
  editBody.value = todo.body ?? ''
  editError.value = null
}

function cancelEdit() {
  editingId.value = null
  editTitle.value = ''
  editBody.value = ''
  editError.value = null
}

async function saveEdit(todo: Todo) {
  const titleResult = validateTitle(editTitle.value)
  if (!titleResult.ok) {
    editError.value = titleResult.message
    return
  }
  const bodyResult = validateBody(editBody.value)
  if (!bodyResult.ok) {
    editError.value = bodyResult.message
    return
  }

  editError.value = null
  try {
    // 始终带上 body：传 null 表示清空详情（契约第 5 节）
    await store.update(todo.id, { title: titleResult.title, body: bodyResult.body })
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
  } else if (
    event.key === 'Enter' &&
    !event.shiftKey &&
    !event.isComposing &&
    event.keyCode !== 229
  ) {
    event.preventDefault()
    void saveEdit(todo)
  }
}

async function onSubmit() {
  if (submitting.value) return

  const titleResult = validateTitle(title.value)
  if (!titleResult.ok) {
    validationError.value = titleResult.message
    return
  }
  const bodyResult = validateBody(body.value)
  if (!bodyResult.ok) {
    validationError.value = bodyResult.message
    return
  }

  clearMessages()
  submitting.value = true
  try {
    await store.add(titleResult.title, bodyResult.body)
    title.value = ''
    body.value = ''
  } catch (e) {
    // 失败时列表不新增，输入框内容保留
    submitError.value = getErrorMessage(e)
  } finally {
    submitting.value = false
  }
}

// 中文输入法选词时按回车只是确认候选词，不应提交表单
let composing = false
let ignoreImplicitSubmit = false

function onCompositionStart() {
  composing = true
}

function onCompositionEnd() {
  composing = false
}

function onBlur() {
  composing = false
}

function onKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter') return

  if (event.isComposing || event.keyCode === 229 || composing) {
    ignoreImplicitSubmit = true
    setTimeout(() => {
      ignoreImplicitSubmit = false
    }, 0)
    return
  }

  event.preventDefault()
  void onSubmit()
}

function onFormSubmit() {
  if (ignoreImplicitSubmit) return
  void onSubmit()
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <p class="eyebrow">TASK / CONSOLE</p>
        <h1 class="heading">待办清单</h1>
        <p class="subtitle">记录、整理、完成 —— 每一件小事都值得被看见。</p>
      </div>
      <div class="stat" :aria-label="`已完成 ${doneCount} 条，共 ${todos.length} 条`">
        <strong>{{ doneCount }}</strong>
        <span>/ {{ todos.length }}</span>
        <small>DONE</small>
      </div>
    </header>

    <p v-if="loadState === 'loading'" class="status" aria-live="polite">
      <span class="spinner" aria-hidden="true"></span>
      正在同步待办…
    </p>

    <div v-else-if="loadState === 'error'" class="state-card load-error" role="alert">
      <p class="message message-error">{{ loadError }}</p>
      <button class="btn retry-button" type="button" @click="store.load()">重试</button>
    </div>

    <template v-else>
      <form class="composer" novalidate @submit.prevent="onFormSubmit">
        <div class="composer-head">
          <span class="composer-mark" aria-hidden="true">+</span>
          <span>新建待办</span>
          <span class="composer-hint">详情可选</span>
        </div>
        <label class="sr-only" for="todo-title">标题</label>
        <input
          id="todo-title"
          v-model="title"
          class="field title-field"
          type="text"
          placeholder="标题：要做什么？"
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
        <label class="sr-only" for="todo-body">详情</label>
        <textarea
          id="todo-body"
          v-model="body"
          class="field body-field"
          rows="3"
          placeholder="详情：补充说明（可选，支持多行）"
          :readonly="submitting"
          :aria-invalid="validationError ? 'true' : undefined"
          :aria-describedby="formError ? 'todo-form-error' : undefined"
          @input="clearMessages"
        ></textarea>
        <div class="composer-foot">
          <p v-if="formError" id="todo-form-error" class="message message-error" role="alert">
            {{ formError }}
          </p>
          <span v-else class="composer-note">标题 1–200 字 · 详情 1–2000 字</span>
          <button class="btn btn-primary add-button" type="submit" :disabled="submitting">
            {{ submitting ? '添加中…' : '添加待办' }}
          </button>
        </div>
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
          <span class="sr-only">搜索标题或详情</span>
          <input
            v-model="keyword"
            class="keyword-input"
            type="search"
            placeholder="搜索标题或详情…"
            aria-label="搜索标题或详情"
          />
        </label>
      </div>

      <p v-if="visibleTodos.length === 0" class="state-card empty">{{ emptyMessage }}</p>
      <ul v-else class="todo-list">
        <li
          v-for="(todo, index) in visibleTodos"
          :key="todo.id"
          class="todo-card"
          :class="{ completed: todo.completed, 'has-body': !!todo.body }"
          :style="{ '--enter-delay': `${Math.min(index, 8) * 30}ms` }"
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
              <label class="sr-only" :for="`edit-title-${todo.id}`">编辑标题</label>
              <input
                :id="`edit-title-${todo.id}`"
                v-model="editTitle"
                class="field edit-field"
                type="text"
                placeholder="标题"
                :aria-invalid="editError ? 'true' : undefined"
                @keydown="onEditKeydown($event, todo)"
              />
              <label class="sr-only" :for="`edit-body-${todo.id}`">编辑详情</label>
              <textarea
                :id="`edit-body-${todo.id}`"
                v-model="editBody"
                class="field edit-field"
                rows="3"
                placeholder="详情（留空表示清除）"
                @keydown="onEditKeydown($event, todo)"
              ></textarea>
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
                <span class="edit-hint">Enter 保存 · Esc 取消</span>
              </div>
              <p v-if="editError" class="message message-error" role="alert">{{ editError }}</p>
            </template>
            <template v-else>
              <div class="todo-title-row">
                <p class="todo-title">{{ todo.title }}</p>
                <span v-if="todo.completed" class="badge">DONE</span>
              </div>
              <p
                v-if="todo.body"
                class="todo-body-text"
                :class="{ clamped: !expanded.has(todo.id) && isLongBody(todo.body) }"
              >
                {{ todo.body }}
              </p>
              <button
                v-if="todo.body && isLongBody(todo.body)"
                class="expand-button"
                type="button"
                :aria-expanded="expanded.has(todo.id)"
                @click="toggleExpand(todo.id)"
              >
                {{ expanded.has(todo.id) ? '收起详情' : '展开详情' }}
              </button>
              <time class="todo-time" :datetime="todo.createdAt">
                <span aria-hidden="true">◇</span> {{ todo.createdAt }}
              </time>
            </template>
          </div>

          <div class="item-actions">
            <button
              v-if="editingId !== todo.id"
              class="icon-button edit-trigger"
              type="button"
              :aria-label="`编辑待办：${todo.title}`"
              :disabled="updatingIds.has(todo.id)"
              @click="startEdit(todo)"
            >
              编辑
            </button>
            <button
              class="icon-button danger"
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
      <p v-if="actionError" class="message message-error action-error" role="alert">
        {{ actionError }}
      </p>
    </template>
  </div>
</template>

<style scoped>
.page {
  max-width: 760px;
  margin: 0 auto;
  padding: 40px 24px 64px;
}

/* 页头： eyebrow / 标题 / 副标题 / 统计徽标的排版层次 */
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 32px;
}

.eyebrow {
  margin-bottom: 8px;
  color: var(--color-accent);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 11px;
  letter-spacing: 0.22em;
}

.heading {
  font-size: 32px;
  font-weight: 600;
  letter-spacing: 0.02em;
  background: linear-gradient(100deg, #f2f7ff, var(--color-accent));
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.subtitle {
  margin-top: 8px;
  color: var(--color-muted);
  font-size: 13px;
}

.stat {
  display: flex;
  flex: 0 0 auto;
  align-items: baseline;
  gap: 3px;
  padding: 10px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
}

.stat strong {
  color: var(--color-accent);
  font-size: 22px;
}

.stat span {
  color: var(--color-muted);
  font-size: 13px;
}

.stat small {
  margin-left: 6px;
  color: var(--color-faint);
  font-size: 10px;
  letter-spacing: 0.12em;
}

/* 新建卡片：比条目更亮一层，强调"入口" */
.composer {
  margin-bottom: 28px;
  padding: 20px;
  border: 1px solid var(--color-border-strong);
  border-radius: 14px;
  background: linear-gradient(145deg, var(--color-surface-2), var(--color-surface));
  box-shadow: var(--shadow-card);
}

.composer-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
  color: var(--color-text);
  font-size: 14px;
  font-weight: 600;
}

.composer-mark {
  display: inline-flex;
  width: 22px;
  height: 22px;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  background: var(--color-accent-dim);
  color: var(--color-accent);
  font-size: 16px;
  line-height: 1;
}

.composer-hint {
  margin-left: auto;
  color: var(--color-faint);
  font-size: 11px;
  font-weight: 400;
}

.field {
  display: block;
  width: 100%;
  padding: 11px 14px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius);
  background: var(--color-control);
  color: var(--color-text);
  font: inherit;
  font-size: 16px;
  transition:
    border-color 0.18s,
    box-shadow 0.18s,
    background-color 0.18s;
}

.field::placeholder {
  color: var(--color-faint);
}

.field:hover {
  border-color: var(--color-accent-muted);
}

.field:focus-visible {
  outline: none;
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

.title-field {
  margin-bottom: 10px;
  font-weight: 500;
}

.body-field,
.edit-field {
  min-height: 80px;
  resize: vertical;
  line-height: 1.6;
}

.composer-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 14px;
}

.composer-note {
  color: var(--color-faint);
  font-size: 11px;
}

.composer-foot .btn {
  margin-left: auto;
}

.add-button {
  padding: 10px 20px;
  font-weight: 600;
}

.add-button:active:not(:disabled),
.icon-button:active:not(:disabled),
.filter-button:active,
.expand-button:active {
  transform: translateY(1px);
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
}

.filters {
  display: flex;
  gap: 4px;
  padding: 4px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-surface);
}

.filter-button {
  padding: 6px 14px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--color-muted);
  font-size: 13px;
  transition:
    background-color 0.18s,
    color 0.18s,
    border-color 0.18s;
}

.filter-button:hover {
  color: var(--color-text);
  background: var(--color-surface-2);
}

.filter-button.active {
  border-color: var(--color-accent-muted);
  background: var(--color-accent-dim);
  color: var(--color-accent);
  font-weight: 600;
}

.filter-button:focus-visible,
.icon-button:focus-visible,
.expand-button:focus-visible,
.retry-button:focus-visible {
  outline: none;
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

.keyword-input {
  width: 210px;
  padding: 9px 12px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius);
  background: var(--color-control);
  color: var(--color-text);
  font: inherit;
  font-size: 16px;
}

.keyword-input::placeholder {
  color: var(--color-faint);
}

.keyword-input:focus-visible {
  outline: none;
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

.status {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 48px 16px;
  color: var(--color-muted);
}

.spinner {
  width: 16px;
  height: 16px;
  border: 2px solid var(--color-border-strong);
  border-top-color: var(--color-accent);
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

.state-card {
  padding: 48px 20px;
  border: 1px dashed var(--color-border-strong);
  border-radius: 14px;
  background: var(--color-surface);
  color: var(--color-muted);
  text-align: center;
}

.todo-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.todo-card {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 18px 20px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface);
  box-shadow: var(--shadow-card);
  transition:
    border-color 0.2s,
    transform 0.2s,
    box-shadow 0.2s,
    opacity 0.2s;
  animation: card-enter 0.32s ease-out both;
  animation-delay: var(--enter-delay, 0ms);
}

.todo-card:hover {
  border-color: var(--color-border-strong);
  transform: translateY(-2px);
  box-shadow: var(--shadow-hover);
}

/* 有详情的卡片用更亮的背景和左侧强调条区分 */
.todo-card.has-body {
  background: linear-gradient(135deg, var(--color-surface-2), var(--color-surface));
  border-left: 2px solid var(--color-accent-muted);
}

.todo-card.completed {
  opacity: 0.7;
}

.todo-card.completed:hover {
  opacity: 0.85;
}

.toggle {
  position: relative;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  margin-top: 2px;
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
  border: 1px solid var(--color-accent-muted);
  border-radius: 6px;
  background: var(--color-control);
  color: var(--color-on-accent);
  font-size: 12px;
  line-height: 1;
  transition:
    background-color 0.18s,
    box-shadow 0.18s;
}

.toggle input:checked + .toggle-box {
  border-color: var(--color-accent);
  background: var(--color-accent);
}

.toggle input:checked + .toggle-box::after {
  content: '✓';
  font-weight: 700;
}

.toggle input:focus-visible + .toggle-box {
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

.todo-body {
  flex: 1 1 auto;
  min-width: 0;
}

.todo-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.todo-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
  overflow-wrap: anywhere;
}

.completed .todo-title {
  color: var(--color-muted);
  text-decoration: line-through;
}

.badge {
  padding: 2px 8px;
  border: 1px solid var(--color-accent-muted);
  border-radius: 999px;
  color: var(--color-accent);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 10px;
  letter-spacing: 0.1em;
}

.todo-body-text {
  margin-top: 8px;
  color: var(--color-muted-body);
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.todo-body-text.clamped {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}

.expand-button {
  margin-top: 6px;
  padding: 2px 0;
  border: none;
  background: none;
  color: var(--color-accent);
  font-size: 12px;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.todo-time {
  display: block;
  margin-top: 10px;
  color: var(--color-faint);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 11px;
  overflow-wrap: anywhere;
}

.edit-field {
  min-height: 0;
  margin-bottom: 8px;
  padding: 8px 10px;
}

.edit-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.edit-hint {
  color: var(--color-faint);
  font-size: 11px;
}

.icon-button {
  flex: 0 0 auto;
  padding: 6px 12px;
  border: 1px solid var(--color-border-strong);
  border-radius: 8px;
  background: var(--color-control);
  color: var(--color-muted);
  font-size: 12px;
  transition:
    border-color 0.18s,
    color 0.18s,
    background-color 0.18s;
}

.icon-button:hover:not(:disabled) {
  border-color: var(--color-accent-muted);
  color: var(--color-text);
}

.icon-button.primary {
  border-color: var(--color-accent-muted);
  color: var(--color-accent);
}

.icon-button.primary:hover:not(:disabled) {
  background: var(--color-accent-dim);
}

.icon-button.danger:hover:not(:disabled) {
  border-color: var(--color-danger);
  color: var(--color-danger);
}

.icon-button:disabled,
.btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.item-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 6px;
}

.message {
  margin-top: 8px;
  font-size: 13px;
}

.message-error {
  color: var(--color-danger);
}

.action-error {
  margin-top: 12px;
  padding: 10px 14px;
  border: 1px solid var(--color-danger);
  border-radius: var(--radius);
  background: var(--color-danger-dim);
}

.retry-button {
  margin-top: 12px;
}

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

@keyframes card-enter {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 520px) {
  .page {
    padding: 28px 16px 48px;
  }

  .page-head {
    margin-bottom: 24px;
  }

  .heading {
    font-size: 26px;
  }

  .subtitle {
    font-size: 12px;
  }

  .toolbar {
    align-items: stretch;
  }

  .keyword-input {
    width: 100%;
  }

  .todo-card {
    flex-wrap: wrap;
    padding: 14px 16px;
  }

  .item-actions {
    width: 100%;
    justify-content: flex-end;
  }
}

@media (prefers-reduced-motion: reduce) {
  .todo-card {
    animation: none;
  }

  .spinner {
    animation-duration: 1.6s;
  }
}
</style>
