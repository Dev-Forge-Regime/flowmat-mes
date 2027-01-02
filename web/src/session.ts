/**
 * Who is signed in. The screens know only this interface: today FlowMat answers, and an OIDC provider can take its place later
 * (FlowMat ADR-079 decision 9).
 */
export interface SessionSource {
  /** The token API calls carry, or null when no one is signed in. */
  accessToken(): string | null
  /**
   * Gets a new token from the sign-in the browser already has; false when there is none. Throws when that could not be found out,
   * which is no reason to sign anyone out. Calls at the same time share one.
   */
  renew(): Promise<boolean>
  signIn(userIdOrEmail: string, password: string): Promise<void>
  signOut(): Promise<void>
}

export class ApiError extends Error {
  /** 0 when no answer came: it is not known whether the request was carried out. */
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export const NO_ANSWER = '서버에 닿지 않습니다. 연결을 확인하세요.'

/** Sends a request and gives the {@code data} of the answer's envelope. */
export async function send(method: string, url: string, body?: unknown, headers: Record<string, string> = {}): Promise<unknown> {
  let response: Response
  try {
    response = await fetch(url, {
      method,
      credentials: 'same-origin',
      headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...headers },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, NO_ANSWER)
  }
  const envelope = (await response.json().catch(() => null)) as { success: boolean; data: unknown; message: string | null } | null
  if (response.ok && envelope?.success) return envelope.data
  // A gateway's own page is no answer from the service either.
  const status = envelope ? response.status : 0
  throw new ApiError(status, envelope?.message || (status === 0 ? NO_ANSWER : `요청이 거절됐습니다(${response.status}).`))
}

/** FlowMat's refresh cookie works once, so tabs take turns under the same lock name as FlowMat's own screens. */
function inTurn<T>(work: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('flowmat-refresh', work) : work()
}

async function withCsrf(path: string) {
  const csrf = (await send('GET', '/api/auth/csrf')) as string
  return send('POST', `/api/auth/${path}`, undefined, { 'X-XSRF-TOKEN': csrf })
}

/**
 * FlowMat's own screens look for the sign-in cookie, which no script can see, only when this mark is there. Without it, someone signed in
 * here would be asked again at FlowMat's.
 */
function markSignedIn(yes: boolean) {
  if (yes) localStorage.setItem('flowmat_refresh_cookie', '1')
  else localStorage.removeItem('flowmat_refresh_cookie')
}

/** FlowMat's sign-in. The access token is kept in memory only; after a reload the refresh cookie brings a new one. */
function flowMatSession(): SessionSource {
  let token: string | null = null
  let renewing: Promise<boolean> | null = null
  return {
    accessToken: () => token,
    renew() {
      renewing ??= inTurn(async () => {
        try {
          token = ((await withCsrf('refresh')) as { accessToken: string }).accessToken
          markSignedIn(true)
          return true
        } catch (error) {
          if (!(error instanceof ApiError) || ![401, 403].includes(error.status)) throw error
          token = null
          if (error.status === 401) markSignedIn(false)
          return false
        }
      }).finally(() => {
        renewing = null
      })
      return renewing
    },
    async signIn(userIdOrEmail, password) {
      const tokens = (await inTurn(() => send('POST', '/api/auth/login', { userIdOrEmail, password }))) as { accessToken: string }
      token = tokens.accessToken
      markSignedIn(true)
    },
    async signOut() {
      await inTurn(() => withCsrf('logout'))
      token = null
      markSignedIn(false)
    },
  }
}

export const session: SessionSource = flowMatSession()
