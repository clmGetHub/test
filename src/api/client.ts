import axios, { type AxiosError, type AxiosRequestConfig } from 'axios'

/**
 * 请求没有到达服务端（断网、超时）时使用的错误码。
 * 契约里的 error.code 只存在于错误响应体中，这种情况下没有响应，所以用前端自己的取值。
 */
export const NETWORK_ERROR = 'NETWORK_ERROR'

/** 统一的接口错误，业务代码通过 catch (e) 拿到，e instanceof ApiError 可判断 */
export class ApiError extends Error {
  /** HTTP 状态码；网络异常等没有响应的情况为 null */
  readonly status: number | null
  /** 契约第 4 节的 error.code；响应体里没有时为 null */
  readonly code: string | null

  constructor(message: string, status: number | null, code: string | null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

const client = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  timeout: 15000,
})

// 契约第 4 节：所有错误响应都是 { error: { code, message } }。
// 这里只读取、不校验取值，响应体不符合该结构时 code 为 null。
function readError(body: unknown): { code: string | null; message: string | null } {
  if (typeof body !== 'object' || body === null) {
    return { code: null, message: null }
  }

  const error = (body as Record<string, unknown>).error
  if (typeof error !== 'object' || error === null) {
    return { code: null, message: null }
  }

  const { code, message } = error as Record<string, unknown>
  return {
    code: typeof code === 'string' ? code : null,
    message: typeof message === 'string' ? message : null,
  }
}

// 响应拦截：把 HTTP 错误统一成 ApiError，并保留契约里的 error.code
client.interceptors.response.use(
  (response) => response,
  (error: AxiosError<unknown>) => {
    const response = error.response
    if (!response) {
      return Promise.reject(new ApiError(error.message, null, NETWORK_ERROR))
    }

    const { code, message } = readError(response.data)
    return Promise.reject(new ApiError(message ?? `HTTP ${response.status}`, response.status, code))
  },
)

async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await client.request<T>(config)
  return response.data
}

/** 接口调用入口：返回的是响应体本身，而不是 axios 的响应对象 */
export const http = {
  get<T>(url: string, config?: AxiosRequestConfig) {
    return request<T>({ ...config, method: 'GET', url })
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig) {
    return request<T>({ ...config, method: 'POST', url, data })
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig) {
    return request<T>({ ...config, method: 'PUT', url, data })
  },
  patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig) {
    return request<T>({ ...config, method: 'PATCH', url, data })
  },
  delete<T>(url: string, config?: AxiosRequestConfig) {
    return request<T>({ ...config, method: 'DELETE', url })
  },
}
