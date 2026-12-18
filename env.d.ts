/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 应用名称，index.html 的 title 和页面头部使用 */
  readonly VITE_APP_TITLE: string
  /** 接口基础路径，例如 /api 或 https://api.example.com */
  readonly VITE_API_BASE_URL: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
