# frontend

待办清单前端，Vue 3 + Vite + TypeScript。接口以《接口契约.md》（v1.0，已冻结）为准，需求见《需求.md》。

## 技术栈

| 用途     | 选型                                    |
| -------- | --------------------------------------- |
| 框架     | Vue 3.5（`<script setup>` 组合式 API）  |
| 构建     | Vite 8                                  |
| 语言     | TypeScript 6 + vue-tsc                  |
| 路由     | Vue Router 5                            |
| 状态管理 | Pinia 4                                 |
| 网络请求 | Axios（统一封装在 `src/api/client.ts`） |
| 代码检查 | ESLint 10 + Prettier                    |

## 环境要求

Node.js `^20.19.0 || >=22.12.0`，npm 10 及以上。

## 常用命令

```bash
npm install          # 安装依赖
npm run dev          # 启动开发服务器，默认 http://localhost:5173
npm run build        # 类型检查后打包，产物在 dist/
npm run preview      # 本地预览打包产物
npm run type-check   # 只做类型检查
npm run lint         # ESLint 检查
npm run lint:fix     # ESLint 检查并自动修复
npm run format       # Prettier 格式化全部文件
npm run format:check # 检查格式是否符合规范
```

## 目录结构

```
src/
├── api/
│   ├── client.ts     Axios 封装：统一的 http 和 ApiError（保留契约里的 error.code）
│   ├── todos.ts      待办的两个接口，并校验成功响应体符合契约
│   └── errors.ts     error.code 到用户提示文案的映射
├── assets/main.css   全局样式与 CSS 变量，含深色模式
├── components/       可复用组件（需要时新建）
├── layouts/          页面布局（DefaultLayout）
├── router/           路由配置
├── stores/todos.ts   待办列表的 Pinia 状态
├── views/            路由对应的页面（HomeView、NotFoundView）
├── types.ts          契约第 1 节的 Todo 数据模型
├── validation.ts     新增待办的前端校验（契约第 3 节）
├── App.vue           根组件
└── main.ts           应用入口
```

代码组织按《代码规范.md》第 3 节执行：HTTP 统一走 `src/api/client.ts`，组件和 store 不直接用 axios 或 fetch；页面放 `views/`，可复用组件放 `components/`；跨页面共享状态放 `stores/`；新路由的 `meta.title` 必填。

约定：

- 组件文件用 PascalCase，页面文件以 `View` 结尾，store 文件用 camelCase。
- 路径别名 `@` 指向 `src`，与 `vite.config.ts`、`tsconfig.app.json` 中的配置一致。
- 新增路由时在 `src/router/index.ts` 的 `routes` 中登记，`meta.title` 必填，框架会自动设置 `document.title`。

## 环境变量

| 文件               | 生效环境 | 说明                                      |
| ------------------ | -------- | ----------------------------------------- |
| `.env`             | 所有     | 公共默认值                                |
| `.env.development` | 开发     | 本地后端代理地址等                        |
| `.env.production`  | 生产     | 生产环境的接口地址                        |
| `.env.local`       | 所有     | 本机私有覆盖，不提交（已在 `.gitignore`） |

- 以 `VITE_` 开头的变量会暴露给浏览器端代码，通过 `import.meta.env.VITE_XXX` 读取，类型声明在 `env.d.ts`。
- 不带前缀的变量只在 `vite.config.ts` 中读取（例如 `API_PROXY_TARGET`），不会打进产物。

### 接口与跨域

开发环境下，浏览器请求 `/api/...` 会被 Vite 转发到 `.env.development` 中 `API_PROXY_TARGET` 指定的后端地址，所以本地联调不需要后端开 CORS。改完后端地址后需要重启开发服务器。

生产环境如果前后端不同源，把 `.env.production` 的 `VITE_API_BASE_URL` 改成完整地址并带上 `/api`（例如 `https://api.example.com/api`），同时让后端配置 CORS。

## 网络请求

所有接口都走 `src/api/client.ts` 的 `http`，业务代码不直接使用 Axios。

```ts
import { ApiError, http } from '@/api/client'

// 返回的是响应体本身，不是 axios 的响应对象
const todos = await http.get<Todo[]>('/todos')

// 错误统一为 ApiError
try {
  await http.post('/todos', { title: '买牛奶' })
} catch (e) {
  if (e instanceof ApiError) {
    console.error(e.status, e.code)
  }
}
```

- HTTP 错误统一转成 `ApiError`，其中 `code` 是契约第 4 节的 `error.code`，响应体里没有时为 `null`；`status` 是 HTTP 状态码。
- 请求没有到达服务端（断网、超时）时 `code` 为 `NETWORK_ERROR`，`status` 为 `null`。
- 契约未列出的字段一律不读。成功响应体不符合契约第 1 节的结构时，`src/api/todos.ts` 抛出 `code` 为 `INVALID_RESPONSE` 的 `ApiError`。
- 页面展示的提示文案由 `src/api/errors.ts` 按 `error.code` 映射，不依赖 `error.message` 和 HTTP 状态码。

## 代码规范

- 提交前跑一遍 `npm run lint`、`npm run type-check` 和 `npm run format:check`。
- Prettier 配置在 `.prettierrc.json`（无分号、单引号、行宽 100），ESLint 已关闭与 Prettier 冲突的规则。
- VS Code 推荐插件见 `.vscode/extensions.json`。
