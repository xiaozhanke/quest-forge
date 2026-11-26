import { fileDownload } from '@/api/file'
import type { AxiosResponse } from 'axios'

/**
 * 从响应头解析下载文件名（优先解析 RFC 5987 filename* UTF-8 编码）
 * @param headers HTTP 响应头
 * @param fallbackName 兜底文件名
 */
export const resolveDispositionFilename = (
  headers: Record<string, unknown> | undefined,
  fallbackName: string,
): string => {
  const contentDisposition = headers?.['content-disposition']
  if (typeof contentDisposition === 'string' && contentDisposition) {
    // 优先匹配 filename* (RFC 5987)
    const starMatches = contentDisposition.match(/filename\*=([^;]+)/i)
    if (starMatches && starMatches[1]) {
      let name = starMatches[1].trim().replace(/^['"]|['"]$/g, '')
      if (name.toLowerCase().startsWith("utf-8''")) {
        name = name.substring(7)
      }
      try {
        return decodeURIComponent(name)
      } catch {
        return name
      }
    }

    // 回退匹配普通 filename
    const matches = contentDisposition.match(/filename="?([^";]+)"?/i)
    if (matches && matches[1]) {
      const name = matches[1].trim().replace(/^['"]|['"]$/g, '')
      try {
        return decodeURIComponent(name)
      } catch {
        return name
      }
    }
  }
  return fallbackName
}

/**
 * 保存 Axios Blob 响应为本地下载文件
 * @param response Axios 响应对象
 * @param fallbackFileName 兜底文件名（当响应头未提供文件名时使用）
 * @param overrideFileName 强制指定文件名（可选）
 */
export const saveBlobResponse = (
  response: AxiosResponse<Blob>,
  fallbackFileName: string,
  overrideFileName?: string,
) => {
  const data = response.data
  const headers = response.headers as Record<string, unknown> | undefined
  const contentType =
    (typeof headers?.['content-type'] === 'string' && headers['content-type']) ||
    'application/octet-stream'

  const finalFileName = overrideFileName || resolveDispositionFilename(headers, fallbackFileName)
  const blob = new Blob([data], { type: contentType })
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = finalFileName
  document.body.appendChild(link)
  link.click()

  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}

/**
 * 通用文件下载方法
 * @param id 文件 ID
 * @param fileName 文件名（可选，如果不传则尝试从 Content-Disposition 头获取，否则使用兜底默认名）
 */
export const downloadFile = async (id: string, fileName?: string) => {
  try {
    const response = await fileDownload(id)
    saveBlobResponse(response, `file_${id}`, fileName)
  } catch (error) {
    console.error('文件下载失败:', error)
    ElMessage.error('文件下载失败，请稍后重试')
  }
}
