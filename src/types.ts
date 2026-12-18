// 《接口契约.md》第 1 节：数据模型 Todo（v1.3 起含 body）
export interface Todo {
  id: number
  title: string
  /** 详情内容；可为空，为空时契约规定为 null（不是空字符串） */
  body: string | null
  completed: boolean
  createdAt: string
}
