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
        <p class="eyebrow"><span class="eyebrow-dot" aria-hidden="true"></span>TASK SPACE</p>
        <h1 class="heading">待办清单</h1>
        <p class="subtitle">把每一件小事，稳稳地放进自己的节奏里。</p>
      </div>
      <div
        class="stat"
        :aria-label="`已完成 ${doneCount} 条，共 ${todos.length} 条`"
        :style="{
          '--progress': todos.length === 0 ? 0 : Math.round((doneCount / todos.length) * 100),
        }"
      >
        <div class="stat-ring" aria-hidden="true">
          <span>{{ doneCount }}</span>
        </div>
        <div class="stat-meta">
          <strong
            >{{ todos.length === 0 ? 0 : Math.round((doneCount / todos.length) * 100) }}%</strong
          >
          <span>已完成</span>
        </div>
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
/* ── 页面骨架：8px 网格 ───────────────────────────────── */
.page {
  max-width: 768px;
  margin: 0 auto;
  padding: 48px 24px 72px;
}

/* ── 页头 ────────────────────────────────────────────── */
.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: 40px;
}

.eyebrow {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: var(--color-accent);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.24em;
}

.eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-accent);
  box-shadow:
    0 0 0 4px var(--color-accent-dim),
    0 0 12px var(--color-accent);
}

.heading {
  font-size: clamp(28px, 5vw, 36px);
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.2;
  background: linear-gradient(105deg, #ffffff 10%, #bfe9f3 55%, var(--color-accent) 100%);
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.subtitle {
  margin-top: 10px;
  color: var(--color-muted);
  font-size: 13px;
  letter-spacing: 0.01em;
}

/* 统计徽标：进度环 + 百分比，不再是方块 */
.stat {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 12px;
  padding: 8px 16px 8px 8px;
  border: 1px solid var(--color-glass-border);
  border-radius: 999px;
  background: var(--color-glass);
  box-shadow:
    var(--shadow-card),
    inset 0 1px 0 var(--color-inner-highlight);
  backdrop-filter: blur(14px);
}

.stat-ring {
  display: grid;
  width: 42px;
  height: 42px;
  place-items: center;
  border-radius: 50%;
  background:
    radial-gradient(closest-side, var(--color-bg-card) 78%, transparent 79% 100%),
    conic-gradient(
      var(--color-accent) 0 calc(var(--progress, 0) * 1%),
      var(--color-track) calc(var(--progress, 0) * 1%) 100%
    );
}

.stat-ring span {
  color: var(--color-text);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 13px;
  font-weight: 700;
}

.stat-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.stat-meta strong {
  color: var(--color-accent);
  font-size: 15px;
}

.stat-meta span {
  color: var(--color-faint);
  font-size: 11px;
}

/* ── 新建卡片 ────────────────────────────────────────── */
.composer {
  position: relative;
  margin-bottom: 32px;
  padding: 24px;
  border: 1px solid var(--color-glass-border);
  border-radius: 18px;
  background: var(--color-glass-strong);
  box-shadow:
    var(--shadow-card),
    inset 0 1px 0 var(--color-inner-highlight);
  backdrop-filter: blur(18px);
  overflow: hidden;
}

.composer::before {
  position: absolute;
  top: 0;
  right: 12%;
  left: 12%;
  height: 1px;
  background: linear-gradient(90deg, transparent, var(--color-accent-soft), transparent);
  content: '';
}

.composer-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
  color: var(--color-text);
  font-size: 14px;
  font-weight: 600;
}

.composer-mark {
  display: inline-grid;
  width: 24px;
  height: 24px;
  place-items: center;
  border: 1px solid var(--color-accent-muted);
  border-radius: 7px;
  background: var(--color-accent-dim);
  color: var(--color-accent);
  font-size: 16px;
  line-height: 1;
  box-shadow: 0 0 14px var(--color-accent-ring);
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
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-control);
  color: var(--color-text);
  font: inherit;
  font-size: 16px;
  box-shadow: inset 0 2px 6px rgb(0 0 0 / 22%);
  transition:
    border-color 0.2s,
    box-shadow 0.2s,
    background-color 0.2s;
}

.field::placeholder {
  color: var(--color-faint);
}

.field:hover {
  border-color: var(--color-border-strong);
  background: var(--color-control-hover);
}

.field:focus-visible {
  outline: none;
  border-color: var(--color-accent);
  background: var(--color-control-hover);
  box-shadow:
    0 0 0 3px var(--color-accent-ring),
    inset 0 1px 0 var(--color-inner-highlight);
}

.title-field {
  margin-bottom: 12px;
  font-weight: 500;
}

.body-field,
.edit-field {
  min-height: 84px;
  resize: vertical;
  line-height: 1.7;
}

.composer-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.composer-note {
  color: var(--color-faint);
  font-size: 11px;
}

.composer-foot .btn {
  margin-left: auto;
}

.add-button {
  padding: 11px 22px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

/* ── 工具条 ──────────────────────────────────────────── */
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
}

.filters {
  display: flex;
  gap: 3px;
  padding: 4px;
  border: 1px solid var(--color-glass-border);
  border-radius: 11px;
  background: var(--color-glass);
  box-shadow: inset 0 1px 3px rgb(0 0 0 / 20%);
  backdrop-filter: blur(12px);
}

.filter-button {
  padding: 7px 14px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--color-muted);
  font-size: 13px;
  transition:
    background-color 0.2s,
    color 0.2s,
    border-color 0.2s,
    box-shadow 0.2s;
}

.filter-button:hover {
  color: var(--color-text);
  background: rgb(255 255 255 / 5%);
}

.filter-button.active {
  border-color: var(--color-accent-muted);
  background: var(--color-accent-dim);
  color: var(--color-accent);
  font-weight: 600;
  box-shadow:
    0 2px 12px var(--color-accent-ring),
    inset 0 1px 0 var(--color-inner-highlight);
}

.filter-button:focus-visible,
.icon-button:focus-visible,
.expand-button:focus-visible,
.retry-button:focus-visible {
  outline: none;
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

.keyword-input {
  width: 220px;
  padding: 10px 14px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-control);
  color: var(--color-text);
  font: inherit;
  font-size: 16px;
  box-shadow: inset 0 2px 6px rgb(0 0 0 / 22%);
  transition:
    border-color 0.2s,
    box-shadow 0.2s;
}

.keyword-input::placeholder {
  color: var(--color-faint);
}

.keyword-input:focus-visible {
  outline: none;
  border-color: var(--color-accent);
  box-shadow: 0 0 0 3px var(--color-accent-ring);
}

/* ── 状态区（加载 / 空 / 错误） ───────────────────────── */
.status {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 64px 16px;
  color: var(--color-muted);
}

.spinner {
  width: 18px;
  height: 18px;
  border: 2px solid var(--color-track);
  border-top-color: var(--color-accent);
  border-radius: 50%;
  box-shadow: 0 0 12px var(--color-accent-ring);
  animation: spin 0.8s linear infinite;
}

.state-card {
  padding: 56px 24px;
  border: 1px dashed var(--color-border-strong);
  border-radius: 18px;
  background: var(--color-glass);
  color: var(--color-muted);
  text-align: center;
  backdrop-filter: blur(10px);
}

/* ── 待办卡片 ────────────────────────────────────────── */
.todo-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.todo-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 14px;
  padding: 20px 22px 18px;
  border: 1px solid var(--color-glass-border);
  border-radius: 16px;
  background: var(--color-glass-strong);
  box-shadow:
    var(--shadow-card),
    inset 0 1px 0 var(--color-inner-highlight);
  backdrop-filter: blur(16px);
  transition:
    border-color 0.22s,
    transform 0.22s,
    box-shadow 0.22s,
    opacity 0.22s;
  animation: card-enter 0.38s cubic-bezier(0.22, 1, 0.36, 1) both;
  animation-delay: var(--enter-delay, 0ms);
  overflow: hidden;
}

.todo-card::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 3px;
  background: linear-gradient(180deg, var(--color-accent), var(--color-accent-secondary));
  content: '';
  opacity: 0.75;
}

.todo-card:hover {
  border-color: var(--color-accent-muted);
  transform: translateY(-3px);
  box-shadow:
    var(--shadow-hover),
    inset 0 1px 0 var(--color-inner-highlight);
}

.todo-card.has-body {
  background: linear-gradient(135deg, var(--color-glass-accent), var(--color-glass-strong) 60%);
}

.todo-card.completed {
  opacity: 0.66;
}

.todo-card.completed:hover {
  opacity: 0.88;
}

/* 勾选框：圆形描边 -> 实心勾选 */
.toggle {
  position: relative;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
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
  width: 22px;
  height: 22px;
  align-items: center;
  justify-content: center;
  border: 1.5px solid var(--color-accent-muted);
  border-radius: 7px;
  background: var(--color-control);
  color: var(--color-on-accent);
  font-size: 13px;
  line-height: 1;
  box-shadow: inset 0 1px 3px rgb(0 0 0 / 30%);
  transition:
    background-color 0.2s,
    box-shadow 0.2s,
    transform 0.15s;
}

.toggle input:hover + .toggle-box {
  border-color: var(--color-accent);
  transform: scale(1.06);
}

.toggle input:checked + .toggle-box {
  border-color: var(--color-accent);
  background: linear-gradient(145deg, var(--color-accent), var(--color-accent-secondary));
  box-shadow:
    0 2px 14px var(--color-accent-ring),
    inset 0 1px 0 var(--color-inner-highlight);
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
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.todo-title {
  color: var(--color-text);
  font-size: 16px;
  font-weight: 650;
  letter-spacing: -0.01em;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.completed .todo-title {
  color: var(--color-muted);
  text-decoration: line-through;
}

.badge {
  padding: 3px 9px;
  border: 1px solid var(--color-accent-muted);
  border-radius: 999px;
  background: var(--color-accent-dim);
  color: var(--color-accent);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.1em;
}

.todo-body-text {
  margin-top: 10px;
  color: var(--color-muted-body);
  font-size: 14px;
  line-height: 1.75;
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
  margin-top: 8px;
  padding: 2px 0;
  border: none;
  background: none;
  color: var(--color-accent);
  font-size: 12px;
  text-decoration: underline;
  text-decoration-color: var(--color-accent-muted);
  text-underline-offset: 4px;
}

.todo-time {
  display: block;
  margin-top: 14px;
  color: var(--color-faint);
  font-family: ui-monospace, 'SFMono-Regular', Consolas, monospace;
  font-size: 11px;
  overflow-wrap: anywhere;
}

.edit-field {
  min-height: 0;
  margin-bottom: 10px;
  padding: 9px 12px;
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
  padding: 7px 13px;
  border: 1px solid var(--color-border-strong);
  border-radius: 8px;
  background: linear-gradient(180deg, var(--color-control-hover), var(--color-control));
  color: var(--color-muted);
  font-size: 12px;
  box-shadow: inset 0 1px 0 var(--color-inner-highlight);
  transition:
    border-color 0.2s,
    color 0.2s,
    background-color 0.2s,
    transform 0.12s;
}

.icon-button:hover:not(:disabled) {
  border-color: var(--color-accent-muted);
  color: var(--color-text);
}

.icon-button:active:not(:disabled) {
  transform: translateY(1px);
}

.icon-button.primary {
  border-color: var(--color-accent-muted);
  background: var(--color-accent-dim);
  color: var(--color-accent);
}

.icon-button.primary:hover:not(:disabled) {
  background: var(--color-accent-dim-strong);
  box-shadow: 0 0 14px var(--color-accent-ring);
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
  margin-top: 10px;
  font-size: 13px;
}

.message-error {
  color: var(--color-danger);
}

.action-error {
  margin-top: 16px;
  padding: 12px 16px;
  border: 1px solid var(--color-danger);
  border-radius: 10px;
  background: var(--color-danger-dim);
}

.retry-button {
  margin-top: 16px;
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

.add-button:active:not(:disabled),
.filter-button:active,
.expand-button:active {
  transform: translateY(1px);
}

@keyframes card-enter {
  from {
    opacity: 0;
    transform: translateY(10px) scale(0.99);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 520px) {
  .page {
    padding: 32px 16px 56px;
  }

  .page-head {
    gap: 12px;
    margin-bottom: 28px;
  }

  .stat {
    padding: 6px 12px 6px 6px;
  }

  .stat-ring {
    width: 36px;
    height: 36px;
  }

  .toolbar {
    align-items: stretch;
  }

  .keyword-input {
    width: 100%;
  }

  .todo-card {
    flex-wrap: wrap;
    gap: 12px;
    padding: 16px 18px 14px;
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
}
</style>
