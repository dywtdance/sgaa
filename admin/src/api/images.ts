import { request } from './http'

export type ImagePurpose = 'photo' | 'article_cover' | 'article_content' | 'event_cover' | 'site'

export interface UploadedImage {
  id: number
  url: string
  thumbUrl: string
  width: number
  height: number
  sizeBytes: number
  mimeType: string
}

export function uploadImage(bizType: ImagePurpose, file: File) {
  const body = new FormData()
  body.append('bizType', bizType)
  body.append('file', file)
  return request<UploadedImage>('/admin/files/images', { method: 'POST', body })
}
