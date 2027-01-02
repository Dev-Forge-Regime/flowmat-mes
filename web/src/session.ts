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
  /** Forgets the token here. The sign-in of the browser, which may be someone else's by now, stays. */
  forget(): void
  /** Calls back when the sign-in this tab works with was ended elsewhere: in another tab or on FlowMat's own screens. */
  whenEnded(listener: () => void): void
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
const SERVER_TROUBLE = '서버에 문제가 생겼습니다.'
const LOOK_FIRST = '저장됐는지 먼저 확인한 뒤 다시 하세요.'

/** What to say when the service did not decide. After a change nobody here knows whether it was saved. */
function undecided(said: string, changes: boolean): string {
  return changes ? `${said} ${LOOK_FIRST}` : said
}

/** Sends a request and gives the {@code data} of the answer's envelope. */
export async function send(method: string, url: string, body?: unknown, headers: Record<string, string> = {}): Promise<unknown> {
  // Signing in or out again is safe.
  const changes = method !== 'GET' && !url.startsWith('/api/auth/')
  let response: Response
  try {
    response = await fetch(url, {
      method,
      // Nothing one person read may be kept for the next one at the terminal.
      cache: 'no-store',
      credentials: 'same-origin',
      headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...headers },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, undecided(NO_ANSWER, changes))
  }
  const envelope = (await response.json().catch(() => null)) as { success: boolean; data: unknown; message: string | null } | null
  if (response.ok && envelope?.success) return envelope.data
  // A gateway's own page is no answer from the service either.
  if (!envelope) throw new ApiError(0, undecided(NO_ANSWER, changes))
  const said = envelope.message
  // Trouble in a server is told in Korean only, and never as an error in what was typed.
  if (response.status >= 500) throw new ApiError(response.status, undecided(said && /[가-힣]/.test(said) ? said : SERVER_TROUBLE, changes))
  throw new ApiError(response.status, said || `요청이 거절됐습니다(${response.status}).`)
}

/** FlowMat's refresh cookie works once, so tabs take turns under the same lock name as FlowMat's own screens. */
function inTurn<T>(work: () => Promise<T>): Promise<T> {
  return navigator.locks ? navigator.locks.request('flowmat-refresh', work) : work()
}

async function withCsrf(path: string) {
  const csrf = (await send('GET', '/api/auth/csrf')) as string
  return send('POST', `/api/auth/${path}`, undefined, { 'X-XSRF-TOKEN': csrf })
}

const MARK = 'flowmat_refresh_cookie'

/**
 * FlowMat's own screens look for the sign-in cookie, which no script can see, only when this mark is there. Without it, someone signed in
 * here would be asked again at FlowMat's. Taking it away tells every other tab that the sign-in is over.
 */
function markSignedIn(yes: boolean) {
  if (yes) localStorage.setItem(MARK, '1')
  else localStorage.removeItem(MARK)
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
    forget() {
      token = null
    },
    whenEnded(listener) {
      const end = () => {
        if (token === null) return
        token = null
        listener()
      }
      // A null key: the whole storage was cleared.
      window.addEventListener('storage', (event) => {
        if (event.key === null || (event.key === MARK && event.newValue === null)) end()
      })
      // A tab that slept, or came back with the browser's back button, may have missed it.
      const look = () => {
        if (localStorage.getItem(MARK) === null) end()
      }
      window.addEventListener('pageshow', look)
      document.addEventListener('visibilitychange', look)
    },
  }
}

export const session: SessionSource = flowMatSession()
