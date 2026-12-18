import { http } from './http'
import type { UploadedImage } from './images'
import type { PageResult, Status } from './system'

export type PhotoStatus = 'published' | 'unpublished'
export type PhotoAspect = 'normal' | 'tall' | 'wide'

export interface PhotoCategoryOption {
  id: number
  name: string
  status: Status
}

export interface AdminPhotoItem {
  id: number
  title: string
  categoryId: number | null
  categoryName: string
  categoryStatus: string
  fileId: number
  image: UploadedImage | null
  aspect: PhotoAspect
  takenDate: string | null
  location: string
  description: string
  status: PhotoStatus
  sort: number
  createTime: string | null
  updateTime: string | null
}

export interface SavePhotoBody {
  title: string
  categoryId: number
  fileId: number
  takenDate?: string | null
  location?: string | null
  description?: string | null
  sort: number
}

export const adminPhotoApi = {
  categories: () => http.get<PhotoCategoryOption[]>('/admin/photos/categories'),
  page: (query: {
    categoryId?: number
    status?: string
    keyword?: string
    page?: number
    size?: number
  }) => http.get<PageResult<AdminPhotoItem>>('/admin/photos', query),
  create: (body: SavePhotoBody) => http.post<AdminPhotoItem>('/admin/photos', body),
  update: (id: number, body: SavePhotoBody) => http.put<AdminPhotoItem>(`/admin/photos/${id}`, body),
  updateSort: (id: number, sort: number) => http.put<AdminPhotoItem>(`/admin/photos/${id}/sort`, { sort }),
  setStatus: (id: number, status: PhotoStatus) =>
    http.post<AdminPhotoItem>(`/admin/photos/${id}/status`, { status }),
}
