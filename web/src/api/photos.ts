import { http } from './http'

export interface PhotoCategory {
  id: number
  name: string
}

export type PhotoAspect = 'normal' | 'tall' | 'wide'

export interface PublicPhoto {
  id: number
  title: string
  categoryId: number | null
  categoryName: string
  url: string
  thumbUrl: string
  width: number
  height: number
  aspect: PhotoAspect
  takenDate: string | null
  location: string
  description: string
  sort: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export const photosApi = {
  categories: () => http.get<PhotoCategory[]>('/photos/categories'),
  page: (query: { categoryId?: number | null; page?: number; size?: number }) =>
    http.get<PageResult<PublicPhoto>>('/photos', {
      categoryId: query.categoryId ?? undefined,
      page: query.page ?? 1,
      size: query.size ?? 12,
    }),
}
