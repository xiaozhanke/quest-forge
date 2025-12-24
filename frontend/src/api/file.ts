import request from '@/utils/request'
import type { AxiosResponse } from 'axios'

/**
 * 上传文件
 * @param file 文件对象
 */
export const fileUpload = (file: File) => {
  const formData = new FormData()
  formData.append('file', file)
  return request.post<void>('/files', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
  })
}

/**
 * 根据文件 ID 下载文件资源
 * @param id 文件 ID
 */
export const fileDownload = (id: string) => {
  return request.get<AxiosResponse<Blob>>(`/files/${id}`, {
    responseType: 'blob',
    showLoading: true,
  })
}
