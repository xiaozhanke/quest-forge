import { fileDownload } from '@/api/file'

/**
 * 通用文件下载方法
 * @param id 文件 ID
 * @param fileName 文件名（可选，如果不传则尝试从 Content-Disposition 头获取，否则使用兜底默认名）
 */
export const downloadFile = async (id: string, fileName?: string) => {
  try {
    // 请求文件流
    const response = await fileDownload(id)

    const data = response.data
    const headers = response.headers

    // 提取 Content-Type
    const contentType = headers['content-type'] || 'application/octet-stream'

    // 确定文件名
    let finalFileName = fileName
    if (!finalFileName) {
      const contentDisposition = headers['content-disposition']
      if (contentDisposition) {
        // 后端使用 ContentDisposition.filename(name, UTF_8) 会生成两种形式：
        // 1. filename="name.txt" (兼容旧浏览器，通常是 ASCII)
        // 2. filename*=UTF-8''encoded_name.txt (现代标准，支持中文)

        // 优先匹配 filename* (RFC 5987)
        const filenameStarRegex = /filename\*=([^;]+)/i
        const starMatches = contentDisposition.match(filenameStarRegex)

        if (starMatches && starMatches[1]) {
          let name = starMatches[1].trim()
          // 去除可能的引号
          name = name.replace(/^['"]|['"]$/g, '')
          // 处理 UTF-8'' 前缀
          if (name.toLowerCase().startsWith("utf-8''")) {
            name = name.substring(7)
          }
          // 解码 URL 编码
          finalFileName = decodeURIComponent(name)
        }

        // 如果没有 filename*，尝试匹配 filename (兼容旧逻辑)
        if (!finalFileName) {
          const filenameRegex = /filename="?([^";]+)"?/i
          const matches = contentDisposition.match(filenameRegex)
          if (matches && matches[1]) {
            let name = matches[1].trim()
            name = name.replace(/^['"]|['"]$/g, '')
            // 解码 URL 编码
            finalFileName = decodeURIComponent(name)
          }
        }
      }
    }

    // 兜底文件名
    if (!finalFileName) {
      finalFileName = `file_${id}`
    }

    // 创建 Blob
    const blob = new Blob([data], { type: contentType })

    // 触发浏览器下载
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = finalFileName
    document.body.appendChild(link)
    link.click()

    // 清理资源
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
  } catch (error) {
    console.error('文件下载失败:', error)
    ElMessage.error('文件下载失败，请稍后重试')
  }
}
