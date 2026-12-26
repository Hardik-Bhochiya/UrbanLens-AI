import { api } from './api'

export type Category = {
  id: string
  code: string
  name: string
  description: string | null
}

export type ComplaintStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'UNDER_REVIEW'
  | 'ASSIGNED'
  | 'IN_PROGRESS'
  | 'RESOLVED'
  | 'CLOSED'
  | 'REJECTED'
  | 'DUPLICATE'

export type ComplaintPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'

export type ComplaintSource = 'MANUAL' | 'AI_ASSISTED'

export type ComplaintSummary = {
  id: string
  referenceNumber: string | null
  municipalityId: string
  citizenId: string
  categoryId: string | null
  categoryCode: string | null
  categoryName: string | null
  municipalAreaId: string | null
  municipalAreaCode: string | null
  municipalAreaName: string | null
  title: string | null
  latitude: number | null
  longitude: number | null
  address: string | null
  source: ComplaintSource
  status: ComplaintStatus
  priority: ComplaintPriority
  submittedAt: string | null
  createdAt: string
  updatedAt: string
}

export type StatusHistoryEntry = {
  id: string
  sequenceNo: number
  oldStatus: ComplaintStatus | null
  newStatus: ComplaintStatus
  changedByUserId: string | null
  reasonCode: string | null
  createdAt: string
}

export type ComplaintDetail = ComplaintSummary & {
  description: string | null
  imageIds: string[]
  statusHistory: StatusHistoryEntry[]
}

export type PageResponse<T> = {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
}

type ApiEnvelope<T> = {
  success: boolean
  data: T
  error: { code: string; message: string; validationErrors: { field: string; code: string }[] } | null
}

export async function listActiveCategories(page = 0, size = 50): Promise<PageResponse<Category>> {
  const res = await api.get<ApiEnvelope<PageResponse<Category>>>('/categories', {
    params: { page, size },
  })
  return res.data.data
}

export async function listMyComplaints(params?: {
  status?: ComplaintStatus | ''
  categoryId?: string
  page?: number
  size?: number
}): Promise<PageResponse<ComplaintSummary>> {
  const query: Record<string, string | number> = {
    page: params?.page ?? 0,
    size: params?.size ?? 20,
  }
  if (params?.status) query.status = params.status
  if (params?.categoryId) query.categoryId = params.categoryId
  const res = await api.get<ApiEnvelope<PageResponse<ComplaintSummary>>>('/complaints/me', {
    params: query,
  })
  return res.data.data
}

export async function getComplaint(id: string): Promise<ComplaintDetail> {
  const res = await api.get<ApiEnvelope<ComplaintDetail>>(`/complaints/${id}`)
  return res.data.data
}

export async function submitComplaint(
  input: {
    categoryId: string
    title: string
    description: string
    latitude: number
    longitude: number
    address?: string
  },
  idempotencyKey = crypto.randomUUID()
): Promise<ComplaintDetail> {
  const res = await api.post<ApiEnvelope<ComplaintDetail>>('/complaints', input, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return res.data.data
}
