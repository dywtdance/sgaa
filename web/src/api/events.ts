import { http } from './http'

export interface EventItem {
  id: number
  title: string
  categoryName: string | null
  location: string | null
  summary: string | null
  startTime: string
  endTime: string
  regDeadline: string
  capacity: number
  registeredCount: number
  phase: 'open' | 'full' | 'deadline' | 'ended'
  phaseText: string
  started: boolean
  showInBanner: boolean
}

export interface EventDetail {
  event: EventItem
  cover: { url: string } | null
  content: string
  registration: { id: number; attendees: number; checkedIn: boolean; createTime: string } | null
  photos: { id: number; title: string; url: string; thumbUrl: string }[]
  articles: { id: number; title: string }[]
}

export interface Registration {
  name: string
  phone: string
  attendees: number
  remark: string
}

export const eventsApi = {
  page: (filter: string, page: number) =>
    http.get<{ records: EventItem[]; total: number }>('/events', { filter, page }),
  detail: (id: number) => http.get<EventDetail>(`/events/${id}`),
  register: (id: number, body: Registration) => http.post<void>(`/events/${id}/registration`, body),
  cancel: (id: number) => http.delete<void>(`/events/${id}/registration`),
}
