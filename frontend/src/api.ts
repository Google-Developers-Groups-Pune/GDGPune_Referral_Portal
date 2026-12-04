export type Me = {
  id: number
  name: string
  email: string
  provider: string
  hasProfile: boolean
  isReferrer: boolean
  isAdmin: boolean
}

export type Profile = {
  pitch: string | null
  experienceLevel: string
  skills: string[]
  rolesWanted: string[]
  githubUrl: string | null
  linkedinUrl: string | null
  portfolioUrl: string | null
  phoneNumber: string | null
  hideFromMyCompany: boolean
  exists: boolean
}

export type Company = {
  id: number
  name: string
  domain: string
  sponsor: boolean
}
export type Companies = {
  referralRequestsLeft: number
  referralRequestsMax: number
  referralBonusCredits: number
  companies: Company[]
}

export type SeekerResponse = {
  responseId: number
  status: string
  referrerName: string
  referrerTitle: string | null
  referrerEmail: string | null
  referrerPhone: string | null
  acceptedAt: string | null
  submittedAt: string | null
  confirmedAt: string | null
  /** True while the referrer's submission screenshot waits for admin review. */
  verificationPending: boolean
}

export type SeekerReferralRequest = {
  id: number
  companyName: string
  roleTitle: string
  jobUrl: string | null
  seekerNote: string | null
  status: string
  createdAt: string
  expiresAt: string
  pendingCount: number
  declinedCount: number
  canContinueWithOtherReferrers: boolean
  otherReferrerCount: number
  creditReturned: boolean
  responses: SeekerResponse[]
}

export type ReferralRequestInboxItem = {
  responseId: number
  requestId: number
  companyName: string
  roleTitle: string
  jobUrl: string | null
  seekerName: string
  experienceLevel: string | null
  skills: string[]
  rolesWanted: string[]
  referralRolePreferences: string[]
  pitch: string | null
  githubUrl: string | null
  linkedinUrl: string | null
  portfolioUrl: string | null
  seekerNote: string | null
  canSharePhone: boolean
  seekerEmail: string | null
  seekerPhone: string | null
  resumeAvailable: boolean
  status: string
  createdAt: string
  acceptedAt: string | null
  submittedAt: string | null
  remindersSent: number
  /** Admin review of the submission screenshot: null until one is uploaded. */
  evidenceStatus: 'pending' | 'approved' | 'rejected' | null
  evidenceNote: string | null
}

export type EvidenceStatus = 'pending' | 'approved' | 'rejected'

export type AdminEvidenceItem = {
  responseId: number
  requestId: number
  companyName: string
  roleTitle: string
  jobUrl: string | null
  seekerName: string
  seekerEmail: string
  referrerName: string
  referrerTitle: string | null
  referrerWorkEmail: string | null
  acceptedAt: string | null
  submittedAt: string | null
  filename: string
  contentType: string
  sizeBytes: number
  /** Identifies the exact screenshot shown; sent back with a review so a replaced one is never judged unseen. */
  sha256: string
  uploadedAt: string
  reviewStatus: EvidenceStatus
  reviewNote: string | null
  reviewedAt: string | null
  reviewerName: string | null
}

export type AdminEvidenceQueue = {
  counts: Record<EvidenceStatus, number>
  /** Most items returned; `counts` covers everything. */
  limit: number
  items: AdminEvidenceItem[]
}

export type Conversation = {
  id: number
  status: 'pending' | 'accepted' | 'declined' | 'completed'
  initiatedBy: 'seeker' | 'referrer'
  myRole: 'seeker' | 'referrer'
  messageCount: number
  otherId: number
  otherName: string
  otherTitle: string | null
  companyName: string | null
  note: string | null
  lastMessage: string | null
}
export type Message = { id: number; senderId: number; mine: boolean; body: string; sentAt: string }
export type Thread = { conversation: Conversation; messageCap: number; messages: Message[] }

export type Referral = {
  id: number
  companyName: string
  referrerName: string
  roleTitle: string | null
  status: 'submitted' | 'under_review' | 'interview' | 'closed'
  updatedAt: string
}

export type Badge = { name: string; token: string }

export type ResumeInfo = {
  filename: string
  contentType: string
  sizeBytes: number
  uploadedAt: string
}

export type ReferrerSettings = {
  verified: boolean
  workEmail: string | null
  companyName: string | null
  openToMeet: boolean
  slotCapacity: number
  referralLimit: number
  referralRolePreferences: string[]
}

// Dev builds point sign-in links at Spring Boot directly (see .env.development); production is same-origin.
export const apiOrigin: string = import.meta.env.VITE_API_ORIGIN ?? ''

export class ApiError extends Error {
  status: number
  /** Seconds from the response's Retry-After header, when the server sent one. */
  retryAfterSeconds?: number
  constructor(status: number, message: string, retryAfterSeconds?: number) {
    super(message)
    this.status = status
    this.retryAfterSeconds = retryAfterSeconds
  }
}

function csrfToken(): string {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)
  return match ? decodeURIComponent(match[1]) : ''
}

export async function api<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const method = init.method ?? 'GET'
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (init.body !== undefined) headers['Content-Type'] = 'application/json'
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = csrfToken()
  const res = await fetch(path, {
    method,
    headers,
    credentials: 'include',
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
  })
  if (!res.ok) {
    let message = 'Something went wrong. Please try again.'
    try {
      const data = await res.json()
      if (data?.message) message = data.message
    } catch {
      /* keep the generic message */
    }
    const retryAfter = Number(res.headers.get('Retry-After'))
    throw new ApiError(res.status, message, retryAfter > 0 ? retryAfter : undefined)
  }
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export async function uploadResume(file: File): Promise<void> {
  const form = new FormData()
  form.set('file', file)
  const res = await fetch('/api/me/resume', {
    method: 'POST',
    credentials: 'include',
    headers: { 'X-XSRF-TOKEN': csrfToken() },
    body: form,
  })
  if (!res.ok) {
    let message = 'Could not upload the resume.'
    try {
      const data = await res.json()
      if (data?.message) message = data.message
    } catch {
    }
    throw new ApiError(res.status, message)
  }
}

/**
 * Marks an accepted referral submitted. The screenshot is optional: with one an admin verifies the referral;
 * without one it is submitted but unverified, and calling this again later with a screenshot sends it for review.
 */
export async function submitReferralScreenshot(requestId: number, file: File | null): Promise<void> {
  const form = new FormData()
  if (file) form.set('screenshot', file)
  const res = await fetch(`/api/referral-requests/${requestId}/submitted`, {
    method: 'POST',
    credentials: 'include',
    headers: { 'X-XSRF-TOKEN': csrfToken() },
    body: form,
  })
  if (!res.ok) {
    let message = file ? 'Could not upload the screenshot.' : 'Could not mark the referral submitted.'
    try {
      const data = await res.json()
      if (data?.message) message = data.message
    } catch {
    }
    throw new ApiError(res.status, message)
  }
}

export async function deleteResume(): Promise<void> {
  const res = await fetch('/api/me/resume', {
    method: 'DELETE',
    credentials: 'include',
    headers: { 'X-XSRF-TOKEN': csrfToken() },
  })
  if (!res.ok) {
    let message = 'Could not remove the resume.'
    try {
      const data = await res.json()
      if (data?.message) message = data.message
    } catch {
    }
    throw new ApiError(res.status, message)
  }
}

export async function downloadPdf(path: string, fallbackFilename: string): Promise<void> {
  const res = await fetch(path, { credentials: 'include' })
  if (!res.ok) {
    let message = 'Could not download the PDF.'
    try {
      const data = await res.json()
      if (data?.message) message = data.message
    } catch {
    }
    throw new ApiError(res.status, message)
  }
  const blob = await res.blob()
  const objectUrl = URL.createObjectURL(blob)
  const disposition = res.headers.get('Content-Disposition')
  const filenameMatch = disposition?.match(/filename="?([^";]+)"?/i)
  const filename = filenameMatch?.[1] ?? fallbackFilename
  const link = document.createElement('a')
  link.href = objectUrl
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(objectUrl)
}

export async function fetchMe(): Promise<Me | null> {
  try {
    return await api<Me>('/api/me')
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return null
    throw e
  }
}

export type AppNotification = {
  id: number
  type: string
  payload: Record<string, unknown>
  read: boolean
  createdAt: string
}

export async function fetchNotifications(): Promise<AppNotification[]> {
  return api<AppNotification[]>('/api/notifications')
}

export async function fetchUnreadCount(): Promise<number> {
  const res = await api<{ count: number }>('/api/notifications/unread-count')
  return res.count
}

export async function markNotificationRead(id: number): Promise<void> {
  await api<void>(`/api/notifications/${id}/read`, { method: 'POST' })
}

export async function markAllNotificationsRead(): Promise<void> {
  await api<void>('/api/notifications/read-all', { method: 'POST' })
}
