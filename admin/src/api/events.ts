import { downloadCsv, http } from './http'
import type { UploadedImage } from './images'
import type { CategoryItem } from './site'

export type EventStatus = 'published' | 'closed' | 'unpublished'

export interface EventItem {
  id: number
  title: string
  categoryId: number | null
  categoryName: string | null
  startTime: string
  endTime: string
  regDeadline: string
  summary: string | null
  location: string | null
  status: EventStatus
  phase: string
  phaseText: string
  capacity: number
  registeredCount: number
  showInBanner: boolean
}

export interface ReviewOption {
  id: number
  title: string
}

export interface EventOptions {
  photos: ReviewOption[]
  articles: ReviewOption[]
}

interface Detail extends EventOptions {
  event: EventItem
  cover: UploadedImage | null
  content: string
  bannerNotice: string | null
}

export interface EventForm {
  title: string
  categoryId: number | null
  location: string
  startTime: string
  endTime: string
  regDeadline: string
  capacity: number
  summary: string
  content: string
  coverFileId: number | null
  showInBanner: boolean
  bannerNotice: string
  photoIds: number[]
  articleIds: number[]
}

export interface Registration {
  id: number
  name: string
  phone: string
  attendees: number
  remark: string | null
  checkedIn: boolean
  checkedInAt: string | null
  createTime: string
}

const base = '/admin/events'
export const eventsApi = {
  page: (query: { page: number; keyword: string; status: string }) =>
    http.get<{ records: EventItem[]; total: number }>(base, query),
  categories: () => http.get<CategoryItem[]>(base + '/categories'),
  detail: (id: number) => http.get<Detail>(base + '/' + id),
  options: (keyword: string) => http.get<EventOptions>(base + '/options', { keyword }),
  save: (id: number | null, body: EventForm) => id === null
    ? http.post<number>(base, body) : http.put<number>(base + '/' + id, body),
  status: (id: number, status: EventStatus) => http.put<void>(`${base}/${id}/status`, { status }),
  roster: (id: number) => http.get<Registration[]>(`${base}/${id}/registrations`),
  checkIn: (id: number, row: number, checkedIn: boolean) =>
    http.put<void>(`${base}/${id}/registrations/${row}/check-in`, { checkedIn }),
  export: (id: number) => downloadCsv(`${base}/${id}/export`),
}
