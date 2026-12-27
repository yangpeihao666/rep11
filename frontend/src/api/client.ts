import axios, { type AxiosRequestConfig } from 'axios'
import { reactive } from 'vue'
import type { ApiResult } from '../types'

// 演示降级状态：任一请求走 mock 后置 true，顶栏/页面标注「演示数据」。
export const demoState = reactive({ active: false, lastError: '' })

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '',
  timeout: 4000,
})
http.interceptors.request.use(cfg => {
  const token = localStorage.getItem('tms-token')
  if (token) cfg.headers.Authorization = `Bearer ${token}`
  return cfg
})

/**
 * 统一请求：解 {code,msg,data}；后端未就绪（无响应/404/5xx）时降级 mock 并标注演示数据。
 * 业务错误（code!=0 且 HTTP 200，或 4xx）正常抛出，不降级，避免掩盖真实问题。
 */
export async function request<T>(cfg: AxiosRequestConfig, mock: () => T): Promise<T> {
  try {
    const res = await http.request<ApiResult<T>>(cfg)
    const body = res.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0 || body.code === 200) return body.data
      throw new Error(body.msg || `请求失败 code=${body.code}`)
    }
    return body as unknown as T
  } catch (e) {
    if (axios.isAxiosError(e) && e.response && e.response.status < 500 && e.response.status !== 404) {
      const msg = (e.response.data as ApiResult<unknown>)?.msg
      throw new Error(msg || `请求失败 HTTP ${e.response.status}`)
    }
    if (e instanceof Error && !axios.isAxiosError(e)) throw e // 业务错误不降级
    demoState.active = true
    demoState.lastError = e instanceof Error ? e.message : String(e)
    return mock()
  }
}
export { http }
