import { execFileSync } from 'node:child_process'
import { createHmac } from 'node:crypto'
import { expect, test, type Page } from '@playwright/test'

const TAG = Date.now().toString(36)
const OWNER = 'demo-owner'
const PASSWORD = 'demo1234'
const VIEWER = `viewer-${TAG}`

/** FlowMat's database of this run only, in the container the script started. */
function sql(statement: string) {
  execFileSync('docker', ['exec', process.env.FLOWMAT_DB!, 'psql', '-U', 'flowmat', '-d', 'flowmat', '-v', 'ON_ERROR_STOP=1', '-c', statement])
}

/** Signs in on the MES's own screen and gives FlowMat's API as that user. */
async function signIn(page: Page, user: string) {
  await page.goto('./')
  await page.getByLabel('아이디 또는 이메일').fill(user)
  await page.getByLabel('비밀번호').fill(PASSWORD)
  const answer = page.waitForResponse((one) => new URL(one.url()).pathname === '/api/auth/login')
  await page.getByRole('button', { name: '로그인' }).click()
  const token = (await (await answer).json()).data.accessToken as string
  await expect(page.getByRole('button', { name: '로그아웃' })).toBeVisible()
  return async <T = Record<string, never>>(method: string, path: string, data?: object): Promise<T> => {
    const response = await page.request.fetch(path, { method, headers: { Authorization: `Bearer ${token}` }, data })
    expect(response.status(), `${method} ${path}: ${await response.text()}`).toBe(200)
    return (await response.json()).data
  }
}

/** The same token, run out an hour ago, signed as FlowMat signs it. */
function expired(authorization: string): string {
  const [header, payload] = authorization.slice('Bearer '.length).split('.') as [string, string]
  const claims = { ...JSON.parse(Buffer.from(payload, 'base64url').toString()), exp: Math.floor(Date.now() / 1000) - 3600 }
  const content = `${header}.${Buffer.from(JSON.stringify(claims)).toString('base64url')}`
  return `Bearer ${content}.${createHmac('sha256', process.env.JWT_SECRET!).update(content).digest('base64url')}`
}

const day = (offset: number) => new Date(Date.now() + 9 * 3600_000 + offset * 86_400_000).toISOString().slice(0, 10)

test('the shop floor with a real FlowMat, from sign-in to a finished job, and what it does when refused or left alone', async ({ page, browser }) => {
  const api = await signIn(page, OWNER)
  const project = (await api<{ projectId: string }>('POST', '/api/projects', { projectName: `MES ${TAG}`, ownerId: OWNER })).projectId
  const item = (code: string, name: string) => api('POST', '/api/items', { projectId: project, itemCode: code, itemName: name, itemType: 'finished_good', unitId: 'unit_ea' })
  await item('BR-1', '브래킷')
  await item('M-1', '볼트')
  // Tomorrow is a holiday in FlowMat.
  await api('POST', '/api/holidays', { projectId: project, date: day(1), name: '쉬는 날' })
  sql(`insert into users(user_id,user_name,user_email,user_pwd,user_birth,user_tel) select '${VIEWER}','Viewer','${VIEWER}@test.local',user_pwd,user_birth,user_tel
    from users where user_id='${OWNER}'; insert into project_member(project_member_id,project_id,user_id,project_role) values('${VIEWER}','${project}','${VIEWER}','viewer')`)

  await test.step('a reload goes on with the session, and the project is FlowMat\'s', async () => {
    await page.reload()
    await page.getByLabel('프로젝트').selectOption({ label: `MES ${TAG}` })
  })

  const dialog = page.getByRole('dialog')
  await test.step('equipment hours leave out FlowMat\'s holiday', async () => {
    await page.getByRole('link', { name: '설비' }).click()
    await page.getByRole('button', { name: '설비 더하기' }).click()
    await dialog.getByLabel('설비 이름').fill('프레스 1호')
    await dialog.getByRole('button', { name: '저장' }).click()
    const press = page.getByRole('listitem').filter({ hasText: '프레스 1호' })
    await press.getByRole('button', { name: '시간과 정지' }).click()
    await press.getByRole('button', { name: '교대 더하기' }).click()
    for (const name of ['토', '일']) await press.getByRole('button', { name, exact: true }).click()
    await press.getByRole('button', { name: '교대 저장' }).click()
    await expect(press.getByRole('status')).toHaveText('교대를 저장했습니다.')
    const id = (await api<{ equipmentId: string }[]>('GET', `/mes-api/equipments?projectId=${project}`))[0]!.equipmentId
    const hours = await api<{ availableHours: number; holidays: string[] }>('GET',
      `/mes-api/equipments/${id}/availability?from=${encodeURIComponent(`${day(0)}T00:00:00+09:00`)}&to=${encodeURIComponent(`${day(3)}T00:00:00+09:00`)}`)
    expect(hours).toMatchObject({ availableHours: 18, holidays: [day(1)] })
  })

  const mine = `/mes-api/projects/${project}/workers/${OWNER}`
  await test.step('people are FlowMat\'s members, and their hours leave out its holiday', async () => {
    await page.getByRole('link', { name: '근무' }).click()
    await expect(page.getByRole('button', { name: 'Viewer 자세히' })).toBeVisible()
    await page.getByRole('region', { name: '내 출퇴근' }).getByRole('button', { name: '출근' }).click()
    await expect(page.getByText('근무 중', { exact: true })).toBeVisible()
    await page.getByRole('button', { name: /^Demo.* 자세히$/ }).click()
    await page.getByRole('button', { name: '교대 더하기' }).click()
    for (const name of ['토', '일']) await page.getByRole('button', { name, exact: true }).click()
    await page.getByRole('button', { name: '교대 저장' }).click()
    await expect(page.getByRole('status')).toHaveText('교대를 저장했습니다.')
    expect(await api('GET', `${mine}/availability?from=${encodeURIComponent(`${day(0)}T00:00:00+09:00`)}&to=${encodeURIComponent(`${day(3)}T00:00:00+09:00`)}`))
      .toMatchObject({ workingHours: 18, holidays: [day(1)] })
    await api('PUT', `${mine}/labor-rates`, { hourlyRate: 15000, effectiveFrom: day(0) })
  })

  await test.step('items are FlowMat\'s, and a routing is approved', async () => {
    await page.getByRole('link', { name: '공정 순서' }).click()
    await page.getByRole('button', { name: 'FlowMat에서 품목 가져오기' }).click()
    await expect(page.getByRole('status')).toContainText('품목 2개를 더하고')
    await page.getByRole('listitem').filter({ hasText: 'BR-1' }).getByRole('button', { name: '공정 순서 만들기' }).click()
    await page.getByRole('button', { name: '단계 더하기' }).click()
    const step = page.getByRole('group', { name: '1단계' })
    await step.getByLabel('단계 이름').fill('절단')
    await step.getByLabel('작업 시간(분)').fill('2')
    await step.getByLabel('설비').selectOption({ label: '프레스 1호' })
    await step.getByRole('button', { name: '자재 더하기' }).click()
    await page.getByRole('button', { name: '저장하고 승인' }).click()
    await expect(page.getByRole('status')).toHaveText('승인했습니다.')
  })

  await test.step('reasons and a job', async () => {
    await page.getByRole('link', { name: '사유' }).click()
    for (const kind of ['멈춤', '불량']) await page.getByRole('region', { name: kind }).getByRole('button', { name: /흔한 사유/ }).click()
    await page.getByRole('link', { name: '현황' }).click()
    await page.getByRole('button', { name: '작업 만들기' }).click()
    await dialog.getByLabel('목표 수량').fill('100')
    await dialog.getByRole('button', { name: '만들기' }).click()
    await expect(page.getByRole('heading', { name: '1번 브래킷' })).toBeVisible()
  })

  await page.getByRole('link', { name: '작업', exact: true }).click()
  await page.getByRole('region', { name: '오늘의 작업' }).getByRole('button', { name: /절단/ }).click()
  const task = page.getByRole('region', { name: '고른 작업' })

  await test.step('started, paused with a reason, started again', async () => {
    await task.getByRole('button', { name: '시작' }).click()
    await task.getByRole('button', { name: '멈춤' }).click()
    await dialog.getByRole('button', { name: '자재 없음' }).click()
    await task.getByRole('button', { name: '다시 시작' }).click()
    await expect(task.getByRole('button', { name: '멈춤' })).toBeVisible()
  })

  await test.step('a token that runs out while a press is sent is renewed, and the press counts once', async () => {
    const presses: { requestId: string; status: number }[] = []
    page.on('response', (one) => {
      if (one.url().endsWith('/events')) presses.push({ requestId: one.request().postDataJSON().requestId, status: one.status() })
    })
    await page.route('**/events', (route) => route.continue({ headers: { ...route.request().headers(), authorization: expired(route.request().headers().authorization!) } }), { times: 1 })
    await task.getByRole('button', { name: '수량 적기' }).click()
    await dialog.getByRole('textbox', { name: '양품' }).fill('7')
    await dialog.getByRole('button', { name: '적기' }).click()
    await expect(task.getByRole('definition').nth(1)).toHaveText('7')
    expect(presses.map((one) => one.status)).toEqual([401, 200])
    expect(presses[0]!.requestId).toBe(presses[1]!.requestId)
    await expect(page.getByRole('alert', { name: '보내지 못한 기록' })).toBeHidden()
  })

  await test.step('a viewer reads and is refused', async () => {
    const other = await (await browser.newContext()).newPage()
    const viewer = await signIn(other, VIEWER)
    await viewer('GET', mine)
    const token = { Authorization: `Bearer ${await other.evaluate(async () => {
      const csrf = (await (await fetch('/api/auth/csrf')).json()).data as string
      return (await (await fetch('/api/auth/refresh', { method: 'POST', headers: { 'X-XSRF-TOKEN': csrf } })).json()).data.accessToken as string
    })}` }
    for (const path of ['attendance', 'attendance-pay', 'labor-rates', 'labor-premiums']) {
      expect((await page.request.get(`${mine}/${path}`, { headers: token })).status(), path).toBe(403)
    }
    await other.getByRole('button', { name: /절단/ }).click()
    await other.getByRole('button', { name: '수량 적기' }).click()
    await other.getByRole('dialog').getByRole('textbox', { name: '양품' }).fill('1')
    await other.getByRole('button', { name: '적기', exact: true }).click()
    await expect(other.getByRole('alert')).toContainText('이 프로젝트를 고칠 권한이 없습니다')
    await expect(other.getByRole('alert', { name: '보내지 못한 기록' })).toBeHidden()
    await other.context().close()
  })

  await test.step('a FlowMat that hangs keeps the press, and it counts once when FlowMat is back', async () => {
    await task.getByRole('button', { name: '완료' }).click()
    await dialog.getByRole('textbox', { name: '양품' }).fill('90')
    await dialog.getByRole('textbox', { name: '불량' }).fill('3')
    await dialog.getByRole('button', { name: '긁힘' }).click()
    const unsent = page.getByRole('alert', { name: '보내지 못한 기록' })
    process.kill(Number(process.env.FLOWMAT_PID), 'SIGSTOP')
    try {
      const since = Date.now()
      await dialog.getByRole('button', { name: '완료' }).click()
      await expect(unsent).toContainText('완료 양품 90, 불량 3 (긁힘)', { timeout: 30_000 })
      expect(Date.now() - since).toBeLessThan(10_000)
    } finally {
      process.kill(Number(process.env.FLOWMAT_PID), 'SIGCONT')
    }
    await unsent.getByRole('button', { name: '다시 보내기' }).click()
    await expect(task.getByText('끝난 작업입니다')).toBeVisible({ timeout: 15_000 })
    await expect(task.getByRole('definition').nth(1)).toHaveText('97')
  })

  await test.step('the foreman sees the reasons, and signing out ends FlowMat\'s session', async () => {
    await page.getByRole('link', { name: '사유' }).click()
    await expect(page.getByRole('region', { name: '불량' }).getByRole('row', { name: /긁힘/ }).getByRole('cell').first()).toHaveText('3')
    await page.getByRole('button', { name: '로그아웃' }).click()
    await expect(page.getByLabel('비밀번호')).toBeVisible()
    await page.reload()
    await expect(page.getByLabel('비밀번호')).toBeVisible()
  })
})

test('FlowMat\'s screens at / and the MES at /mes/ share one sign-in', async ({ page }) => {
  // FlowMat's own screens load at the root, and not the MES's.
  await page.goto('/')
  await expect(page).not.toHaveTitle('FlowMat MES')
  const other = await page.context().newPage()
  await other.goto('/mes')
  await expect(other).toHaveURL(/\/mes\/$/)
  await expect(other.getByRole('link', { name: /FlowMat 화면/ })).toHaveAttribute('href', '/?next=%2Fmes%2F')

  // Signed in on FlowMat's origin, the MES opens without asking again, in two tabs at once, and a reload of both keeps them.
  const login = await page.evaluate(async (password) => (await fetch('/api/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ userIdOrEmail: 'demo-owner', password }),
  })).status, PASSWORD)
  expect(login).toBe(200)
  const second = await page.context().newPage()
  for (let round = 0; round < 2; round++) {
    await Promise.all([page.reload(), other.goto('/mes/'), second.goto('/mes/#/board')])
    for (const tab of [other, second]) await expect(tab.getByRole('button', { name: '로그아웃' })).toBeVisible()
  }
  await expect(second.getByRole('link', { name: '현황' })).toHaveAttribute('aria-current', 'page')
  await other.getByRole('button', { name: '로그아웃' }).click()
  await expect(other.getByLabel('비밀번호')).toBeVisible()
  await second.reload()
  await expect(second.getByLabel('비밀번호')).toBeVisible()

  // The other way round: signed in at the MES's own form, FlowMat's screens open without asking, and signing out here ends that too.
  const asks = page.locator('input[type=password]')
  await page.reload()
  await expect(asks).toBeVisible()
  await signIn(other, 'demo-owner')
  await page.reload()
  await expect(page.getByText(/Demo Manufacturing Project/).first()).toBeVisible()
  await expect(asks).toBeHidden()
  await other.getByRole('button', { name: '로그아웃' }).click()
  await expect(other.getByLabel('비밀번호')).toBeVisible()
  await page.reload()
  await expect(asks).toBeVisible()
})
