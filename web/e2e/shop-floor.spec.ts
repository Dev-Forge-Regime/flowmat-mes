import { AxeBuilder } from '@axe-core/playwright'
import { expect, test, type Locator, type Page } from '@playwright/test'

let count = 0

async function signIn(page: Page, user = 'kim') {
  await page.goto('./')
  await page.getByLabel('아이디 또는 이메일').fill(user)
  await page.getByLabel('비밀번호').fill('x')
  await page.getByRole('button', { name: '로그인' }).click()
  await expect(page.getByRole('link', { name: '작업', exact: true })).toBeVisible()
}

/** An item with an approved one-step or two-step routing and a job for 100 of it, all made on the screens. */
async function makeJob(page: Page, steps: string[], equipment?: string, more?: (step: Locator) => Promise<void>) {
  const code = `T${Date.now()}${count++}`
  await page.getByRole('link', { name: '공정 순서' }).click()
  await page.getByRole('button', { name: '품목 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('품목 코드').fill(code)
  await dialog.getByLabel('품목 이름').fill(`손잡이 ${code}`)
  await dialog.getByRole('button', { name: '더하기' }).click()
  await page.getByRole('listitem').filter({ hasText: code }).getByRole('button', { name: '공정 순서 만들기' }).click()
  for (const [index, name] of steps.entries()) {
    await page.getByRole('button', { name: '단계 더하기' }).click()
    const step = page.getByRole('group', { name: `${index + 1}단계` })
    await step.getByLabel('단계 이름').fill(name)
    await step.getByLabel('작업장').fill('1라인')
    await step.getByLabel('작업 시간(분)').fill('30')
    if (equipment) await step.getByLabel('설비').selectOption({ label: equipment })
    if (more) await more(step)
  }
  await looksRight(page)
  await page.getByRole('button', { name: '저장하고 승인' }).click()
  await expect(page.getByRole('status')).toHaveText('승인했습니다.')

  await page.getByRole('link', { name: '현황' }).click()
  await page.getByRole('button', { name: '작업 만들기' }).click()
  await dialog.getByLabel('품목').selectOption({ label: `${code} 손잡이 ${code} (EA)` })
  await dialog.getByLabel('목표 수량').fill('100')
  await dialog.getByRole('button', { name: '만들기' }).click()
  await expect(dialog).toBeHidden()
  await expect(page.getByRole('heading', { name: code })).toBeVisible()
  return code
}

async function openTask(page: Page, code: string, step: string) {
  await page.getByRole('link', { name: '작업', exact: true }).click()
  await page.getByRole('region', { name: '오늘의 작업' }).getByRole('button', { name: new RegExp(`${step}.*${code}`) }).click()
  return page.getByRole('region', { name: '고른 작업' })
}

/** Nothing makes the page scroll sideways, and axe finds no accessibility problem. */
async function looksRight(page: Page) {
  const wide = await page.evaluate(() => {
    const width = document.documentElement.clientWidth
    if (document.documentElement.scrollWidth <= width) return []
    return [...document.querySelectorAll('body *')].filter((one) => one.getBoundingClientRect().right > width + 1)
      .map((one) => `${one.tagName}.${one.className} ${Math.round(one.getBoundingClientRect().right)}`)
  })
  expect(wide, 'elements wider than the screen').toEqual([])
  const { violations } = await new AxeBuilder({ page }).analyze()
  expect(violations.map((one) => `${one.id}: ${one.nodes.map((node) => node.html).join(' ')}`)).toEqual([])
}

for (const [name, width, height, dark] of [['phone', 390, 844, false], ['tablet', 1024, 768, true], ['desk', 1280, 800, false]] as const) {
  test(`a job goes from the routing to done on a ${name}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await signIn(page)
    if (dark) await page.getByRole('button', { name: '어둡게' }).click()
    const code = await makeJob(page, ['절단', '조립'])
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('board.png') })

    const task = await openTask(page, code, '절단')
    await task.getByRole('button', { name: '시작' }).click()
    await expect(task.getByText('하는 중')).toBeVisible()
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('task.png') })

    await task.getByRole('button', { name: '수량 적기' }).click()
    const dialog = page.getByRole('dialog')
    for (const key of ['4', '0']) await dialog.getByRole('button', { name: key, exact: true }).click()
    await dialog.getByRole('textbox', { name: '불량' }).click()
    await dialog.getByRole('button', { name: '2', exact: true }).click()
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('quantity.png') })
    await dialog.getByRole('button', { name: '적기' }).click()
    await task.getByRole('button', { name: '멈춤' }).click()
    await task.getByRole('button', { name: '다시 시작' }).click()
    await task.getByRole('button', { name: '완료' }).click()
    await dialog.getByRole('button', { name: '양품에 남은 60 모두' }).click()
    await dialog.getByRole('button', { name: '완료' }).click()
    await expect(task.getByText('끝난 작업입니다')).toBeVisible()
    await expect(task.getByRole('definition').nth(1)).toHaveText('100')

    await page.getByRole('link', { name: '현황' }).click()
    const row = page.getByRole('listitem').filter({ hasText: code }).getByRole('row', { name: /절단/ })
    await expect(row).toContainText('끝남')
    await row.getByRole('button', { name: '고치기' }).click()
    await dialog.getByLabel('양품 합계').fill('98')
    await dialog.getByRole('button', { name: '수량 고치기' }).click()
    await expect(row.getByRole('cell').nth(1)).toHaveText('98')
  })
}

test('a press whose answer is lost waits through a reload and a sign-in, and counts once', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단', '조립'])
  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: '시작' }).click()
  await task.getByRole('button', { name: '수량 적기' }).click()
  // The service carries the press out, and the answer never arrives.
  await page.route('**/events', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
  await page.getByRole('dialog').getByRole('textbox', { name: '양품' }).fill('30')
  await page.getByRole('dialog').getByRole('button', { name: '적기' }).click()
  const unsent = page.getByRole('alert', { name: '보내지 못한 기록' })
  await expect(unsent).toContainText(/절단 수량 양품 30, 불량 0/)
  await expect(task.getByRole('button', { name: '완료' })).toBeDisabled()
  await looksRight(page)

  // It is there whichever task is open, after a reload, and after signing out and in.
  await openTask(page, code, '조립')
  await expect(unsent).toBeVisible()
  await page.reload()
  await expect(unsent).toBeVisible()
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(page.getByLabel('비밀번호')).toBeVisible()
  await signIn(page)
  await unsent.getByRole('button', { name: '다시 보내기' }).click()
  await expect(unsent).toBeHidden()
  await expect((await openTask(page, code, '절단')).getByRole('definition').nth(1)).toHaveText('30')
  await page.reload()
  await expect(page.getByRole('heading', { name: '오늘의 작업' })).toBeVisible()
  await expect(unsent).toBeHidden()
})

test('a reload before the answer does not lose the press', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  const task = await openTask(page, code, '절단')
  await page.route('**/events', () => {}, { times: 1 })
  await task.getByRole('button', { name: '시작' }).click()
  await page.reload()
  const unsent = page.getByRole('alert', { name: '보내지 못한 기록' })
  await unsent.getByRole('button', { name: '다시 보내기' }).click()
  await expect(unsent).toBeHidden()
  await expect((await openTask(page, code, '절단')).getByText('하는 중')).toBeVisible()
})

test('a press left by someone else is sent only after a word on whose it is', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  const task = await openTask(page, code, '절단')
  await page.route('**/events', (route) => route.abort(), { times: 1 })
  await task.getByRole('button', { name: '시작' }).click()
  const unsent = page.getByRole('alert', { name: '보내지 못한 기록' })
  await expect(unsent).not.toContainText('kim의 기록')
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(page.getByLabel('비밀번호')).toBeVisible()

  await signIn(page, 'lee')
  await expect(unsent).toContainText('kim의 기록')
  await unsent.getByRole('button', { name: '다시 보내기' }).click()
  const dialog = page.getByRole('dialog', { name: 'kim의 기록입니다' })
  await looksRight(page)
  await dialog.getByRole('button', { name: '닫기' }).click()
  await expect(unsent).toBeVisible()
  await unsent.getByRole('button', { name: '다시 보내기' }).click()
  await dialog.getByRole('button', { name: 'lee의 이름으로 보내기' }).click()
  await expect(unsent).toBeHidden()
  await expect((await openTask(page, code, '절단')).getByText('하는 중')).toBeVisible()
})

test('a task is worked with the keyboard alone', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  await openTask(page, code, '절단')
  const press = async (name: string) => {
    await page.getByRole('button', { name, exact: true }).focus()
    await page.keyboard.press('Enter')
  }
  await press('시작')
  await expect(page.getByRole('button', { name: '멈춤' })).toBeVisible()
  await press('완료')
  await expect(page.getByRole('dialog').getByRole('textbox', { name: '양품' })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toBeHidden()
  await press('완료')
  await page.keyboard.type('100')
  await page.keyboard.press('Enter')
  await expect(page.getByText('끝난 작업입니다')).toBeVisible()
})

test('a reload keeps the session, and an editor cannot approve', async ({ page }) => {
  await signIn(page, 'lee')
  await page.reload()
  await page.getByRole('link', { name: '공정 순서' }).click()
  await page.getByRole('button', { name: 'FlowMat에서 품목 가져오기' }).click()
  await expect(page.getByRole('status')).toContainText('품목')
  const bolt = page.getByRole('listitem').filter({ hasText: 'M-1' })
  await bolt.getByRole('button', { name: '공정 순서 만들기' }).click()
  await page.getByRole('button', { name: '저장하고 승인' }).click()
  await expect(page.getByText('승인하지 못했습니다. 프로젝트 소유자만')).toBeVisible()
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(page.getByLabel('비밀번호')).toBeVisible()
})

test('a lost connection while the sign-in is renewed does not sign anyone out', async ({ page }) => {
  await signIn(page)
  await page.route('**/mes-api/**', (route) => route.fulfill({ status: 401, json: { success: false, data: null, message: '만료' } }))
  await page.route('**/api/auth/refresh', (route) => route.abort())
  await page.getByRole('link', { name: '현황' }).click()
  await expect(page.getByRole('alert')).toContainText('서버에 닿지 않습니다')
  await expect(page.getByLabel('비밀번호')).toBeHidden()

  await page.reload()
  await expect(page.getByRole('button', { name: '다시 시도' })).toBeVisible()
  await page.unrouteAll()
  await page.getByRole('button', { name: '다시 시도' }).click()
  await expect(page.getByRole('heading', { name: '진행 현황' })).toBeVisible()
})

test('signing out in one tab or in FlowMat ends the others at once, with nothing left on the screen', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  const other = await page.context().newPage()
  await other.goto('./#/board')
  await expect(other.getByRole('heading', { name: code })).toBeVisible()
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(other.getByLabel('비밀번호')).toBeVisible()
  await expect(other.getByText(code)).toHaveCount(0)
  await expect(other.getByLabel('프로젝트')).toHaveCount(0)

  // FlowMat's own screens take the mark away when someone signs out there.
  await signIn(page, 'lee')
  await other.evaluate(() => localStorage.removeItem('flowmat_refresh_cookie'))
  await expect(page.getByLabel('비밀번호')).toBeVisible()
})

test('what the last person pressed never goes under the next one\'s name', async ({ page }) => {
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  const task = await openTask(page, code, '절단')
  // Somebody else signed in to this browser without a word to this tab, and the token has run out.
  await page.evaluate(() => fetch('/api/auth/login', { method: 'POST', body: JSON.stringify({ userIdOrEmail: 'lee' }) }))
  const sent: (string | undefined)[] = []
  await page.route('**/events', (route) => {
    sent.push(route.request().headers().authorization)
    return route.fulfill({ status: 401, json: { success: false, data: null, message: '만료' } })
  })
  await task.getByRole('button', { name: '시작' }).click()
  await expect(page.getByLabel('비밀번호')).toBeVisible()
  expect(sent).toEqual(['Bearer kim'])
})

test('a proxy without an answer behind it is told in Korean, keeps the sign-in and the address, and a change says to look first', async ({ page }) => {
  const badGateway = { status: 502, contentType: 'text/html', body: '<html><h1>502 Bad Gateway</h1></html>' }
  await signIn(page)
  await page.getByRole('link', { name: '현황' }).click()
  await expect(page.getByRole('heading', { name: '진행 현황' })).toBeVisible()
  await page.route('**/api/auth/refresh', (route) => route.fulfill(badGateway))
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('서버에 닿지 않습니다')
  await expect(page.getByLabel('비밀번호')).toBeHidden()
  await page.unrouteAll()
  await page.getByRole('button', { name: '다시 시도' }).click()
  await expect(page.getByRole('heading', { name: '진행 현황' })).toBeVisible()

  await page.getByRole('link', { name: '설비' }).click()
  await page.getByRole('button', { name: '설비 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('설비 이름').fill('톱')
  await page.route('**/mes-api/equipments', (route) => route.fulfill(badGateway))
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('서버에 닿지 않습니다. 연결을 확인하세요. 저장됐는지 먼저 확인한 뒤 다시 하세요.')
  await page.unrouteAll()
  await page.route('**/mes-api/equipments', (route) => route.fulfill({ status: 503, json: { success: false, data: null, message: 'Service Unavailable' } }))
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('서버에 문제가 생겼습니다. 저장됐는지 먼저 확인한 뒤 다시 하세요.')
})

test('equipment gets shifts and downtime, and a routing step picks it', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  await page.getByRole('link', { name: '설비' }).click()
  await page.getByRole('button', { name: '설비 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('설비 이름').fill('프레스 1호')
  await dialog.getByLabel('설비 코드').fill('PRESS-1')
  await dialog.getByLabel('시간당 생산량').fill('120')
  await dialog.getByRole('button', { name: '저장' }).click()
  const press = page.getByRole('listitem').filter({ hasText: '프레스 1호' })
  await expect(press).toContainText('시간당 120')
  await expect(press.getByRole('definition').first()).toHaveText('24시간')
  await press.getByRole('button', { name: '시간과 정지' }).click()
  await press.getByRole('button', { name: '교대 더하기' }).click()
  await press.getByRole('button', { name: '토' }).click()
  await press.getByRole('button', { name: '교대 저장' }).click()
  await expect(press).toContainText('한 주에 54시간')
  await expect(press.getByRole('definition').first()).not.toHaveText('24시간')
  await press.getByLabel('시작').last().fill('2027-02-01T09:00')
  await press.getByLabel('끝').last().fill('2027-02-01T08:00')
  await press.getByRole('button', { name: '정지 더하기' }).click()
  await expect(press.getByRole('alert')).toContainText('뒤여야')
  await press.getByLabel('끝').last().fill('2027-02-01T12:00')
  await press.getByLabel('까닭').fill('벨트 바꿈')
  await press.getByRole('button', { name: '정지 더하기' }).click()
  await expect(press).toContainText('벨트 바꿈')
  await looksRight(page)

  await page.getByRole('button', { name: '설비 더하기' }).click()
  await dialog.getByLabel('설비 이름').fill('다른 것')
  await dialog.getByLabel('설비 코드').fill('PRESS-1')
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('같은 설비 코드가 이미 있습니다.')
  await dialog.getByRole('button', { name: '닫기' }).click()

  const code = await makeJob(page, ['절단'], '프레스 1호')
  await expect(await openTask(page, code, '절단')).toContainText('1라인 · 프레스 1호')
})

test('reasons are picked on the floor and add up for the foreman', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  await page.getByRole('link', { name: '사유' }).click()
  for (const kind of ['멈춤', '설비 정지', '불량']) {
    const section = page.getByRole('region', { name: kind })
    await section.getByRole('button', { name: /흔한 사유로 채우기/ }).click()
    await expect(section.getByText(/고르는 목록 \([45]개\)/)).toBeVisible()
  }
  await looksRight(page)

  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: '시작' }).click()
  await task.getByRole('button', { name: '멈춤' }).click()
  const dialog = page.getByRole('dialog')
  await looksRight(page)
  await dialog.getByRole('button', { name: '설비 고장' }).click()
  await task.getByRole('button', { name: '완료' }).click()
  await dialog.getByRole('textbox', { name: '양품' }).fill('97')
  await dialog.getByRole('textbox', { name: '불량' }).fill('3')
  await dialog.getByRole('button', { name: '긁힘' }).click()
  await looksRight(page)
  await dialog.getByRole('button', { name: '완료' }).click()
  await expect(task.getByText('끝난 작업입니다')).toBeVisible()

  await page.getByRole('link', { name: '사유' }).click()
  await expect(page.getByRole('region', { name: '멈춤' }).getByRole('row', { name: /설비 고장/ })).toContainText('0분')
  await expect(page.getByRole('region', { name: '불량' }).getByRole('row', { name: /긁힘/ }).getByRole('cell').first()).toHaveText('3')
  await looksRight(page)
})

for (const [name, width, height, dark] of [['phone', 390, 844, false], ['tablet', 1024, 768, true]] as const) {
  test(`people clock in once and keep their own week on a ${name}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await signIn(page, 'lee')
    if (dark) await page.getByRole('button', { name: '어둡게' }).click()
    await page.getByRole('link', { name: '근무' }).click()
    const mine = page.getByRole('region', { name: '내 출퇴근' })
    // The service records the clock-in, and the answer never arrives: the screen finds out by reading again.
    await expect(mine.getByRole('button', { name: '출근' })).toBeVisible()
    let lost = false
    await page.route('**/attendance', async (route) => {
      if (lost || route.request().method() !== 'POST') return route.continue()
      lost = true
      await route.fetch()
      await route.abort()
    })
    await mine.getByRole('button', { name: '출근' }).click()
    await expect(mine.getByText('근무 중', { exact: true })).toBeVisible()
    await mine.getByRole('button', { name: '퇴근' }).click()
    await expect(mine.getByText('근무 중이 아님')).toBeVisible()
    await mine.getByRole('button', { name: '출근' }).click()
    await mine.getByRole('button', { name: '퇴근' }).click()
    await expect(mine.getByText('근무 중이 아님')).toBeVisible()
    await mine.getByText(/^최근 7일/).click()
    const lines = mine.getByRole('button', { name: /출퇴근 취소$/ })
    await expect(lines).toHaveCount(2)
    for (const left of [1, 0]) {
      await lines.first().click()
      await page.getByRole('dialog').getByLabel('까닭').fill('잘못 누름')
      await page.getByRole('dialog').getByRole('button', { name: '출퇴근 취소' }).click()
      await expect(lines).toHaveCount(left)
    }
    await expect(mine.getByText(/취소됨\(lee: 잘못 누름\)/)).toHaveCount(name === 'phone' ? 2 : 4)

    const me = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: 'lee (나)' }) })
    await me.getByRole('button', { name: 'lee 자세히' }).click()
    await me.getByRole('button', { name: '교대 더하기' }).click()
    await me.getByLabel('시작').last().fill('08:00')
    await me.getByLabel('끝').last().fill('12:00')
    await me.getByRole('button', { name: '교대 저장' }).click()
    await expect(me).toContainText(name === 'phone' ? '한 주에 20시간' : '겹칩니다')
    await me.getByLabel('첫날').fill('2041-03-06')
    await me.getByLabel('까닭').fill('교육')
    await me.getByRole('button', { name: '쉬는 날 더하기' }).click()
    await expect(me).toContainText('2041-03-06 · 교육')
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('people.png'), fullPage: true })
    await me.getByRole('button', { name: '2041-03-06 쉬는 날 지우기' }).click()
    await expect(me).not.toContainText('교육')

    // The owner's week can be read and not changed, and their attendance is not offered.
    await page.getByRole('button', { name: '김공장 자세히' }).click()
    const boss = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: /^김공장/ }) })
    await expect(boss.getByRole('button', { name: '교대 저장' })).toBeHidden()
    await expect(boss).not.toContainText('출퇴근')
  })
}

test('the owner writes down a missed attendance for someone else', async ({ page }) => {
  await signIn(page)
  await page.getByRole('link', { name: '근무' }).click()
  await page.getByRole('button', { name: 'lee 자세히' }).click()
  const lee = page.getByRole('region', { name: 'lee 출퇴근' })
  await lee.getByText(/^최근 7일/).click()
  await lee.getByRole('button', { name: '빠진 출퇴근 적기' }).click()
  const dialog = page.getByRole('dialog')
  const day = await page.evaluate(() => new Date(Date.now() - 2 * 86_400_000).toLocaleDateString('sv-SE'))
  await dialog.getByLabel('출근').fill(`${day}T09:00`)
  await dialog.getByLabel('퇴근').fill(`${day}T08:00`)
  await dialog.getByRole('button', { name: '적기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('뒤여야')
  await dialog.getByLabel('퇴근').fill(`${day}T18:00`)
  await dialog.getByRole('button', { name: '적기' }).click()
  await expect(lee).toContainText('9시간 0분')
  await expect(lee).toContainText('김공장 적음')
  await looksRight(page)
})

test('a clock-in that was not sent waits for a decision and never lends its time to the next day', async ({ page }) => {
  const evening = new Date(Date.now() - 86_400_000)
  await page.clock.install({ time: evening })
  await signIn(page)
  await page.getByRole('link', { name: '근무' }).click()
  const mine = page.getByRole('region', { name: '내 출퇴근' })
  const clockIn = mine.getByRole('button', { name: '출근', exact: true })
  await expect(clockIn).toBeVisible()
  let down = true
  const sent: string[] = []
  await page.route('**/attendance', async (route) => {
    if (route.request().method() !== 'POST') return route.continue()
    if (down) return route.abort()
    sent.push(route.request().postDataJSON().clockIn)
    return route.continue()
  })
  await clockIn.click()
  const unsent = mine.getByRole('alert').filter({ hasText: '출근을 보내지 못했습니다' })
  await expect(unsent).toBeVisible()
  await expect(clockIn).toBeDisabled()
  await looksRight(page)

  // The next day, after a reload: it still says which time it is, and pressing 출근 needs a word on it first.
  down = false
  await page.clock.setSystemTime(new Date())
  await page.reload()
  await expect(unsent).toContainText(evening.toLocaleString('ko-KR', { timeZone: 'Asia/Seoul', month: 'numeric', day: 'numeric' }))
  await expect(clockIn).toBeDisabled()
  await unsent.getByRole('button', { name: '버리기' }).click()
  await expect(unsent).toBeHidden()
  await clockIn.click()
  await expect(mine.getByText('근무 중', { exact: true })).toBeVisible()
  expect(sent).toHaveLength(1)
  expect(Date.now() - Date.parse(sent[0]!)).toBeLessThan(60_000)
  await mine.getByRole('button', { name: '퇴근' }).click()
  await expect(clockIn).toBeEnabled()

  // Sent again on request, it goes with its own number and time, and counts once.
  await page.unrouteAll()
  down = true
  let first = ''
  await page.route('**/attendance', (route) => {
    if (route.request().method() !== 'POST') return route.continue()
    if (!down) return route.continue()
    first = route.request().postData()!
    return route.abort()
  })
  await clockIn.click()
  await expect(unsent).toBeVisible()
  down = false
  const again = page.waitForRequest((one) => one.method() === 'POST' && one.url().endsWith('/attendance'))
  await unsent.getByRole('button', { name: /출근 보내기$/ }).click()
  expect((await again).postData()).toBe(first)
  await expect(mine.getByText('근무 중', { exact: true })).toBeVisible()
  await mine.getByRole('button', { name: '퇴근' }).click()
  await expect(clockIn).toBeEnabled()
})

test('the reason for a day off is not shown to other members', async ({ page }) => {
  await signIn(page)
  await page.getByRole('link', { name: '근무' }).click()
  await page.getByRole('button', { name: '김공장 자세히' }).click()
  await page.getByLabel('첫날').fill('2041-04-01')
  await page.getByLabel('까닭').fill('병원')
  await page.getByRole('button', { name: '쉬는 날 더하기' }).click()
  await expect(page.getByText('2041-04-01 · 병원')).toBeVisible()
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(page.getByLabel('비밀번호')).toBeVisible()
  await signIn(page, 'lee')
  await page.getByRole('link', { name: '근무' }).click()
  await page.getByRole('button', { name: '김공장 자세히' }).click()
  await expect(page.getByText('2041-04-01', { exact: true })).toBeVisible()
  await expect(page.getByText('병원')).toBeHidden()
})

test('a step is finished only with its required checks, and the foreman sees what was wrong', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  const code = await makeJob(page, ['절단'], undefined, async (step) => {
    for (const [index, name] of ['압력', '외관', '청소'].entries()) {
      await step.getByRole('button', { name: '확인 더하기' }).click()
      await step.getByLabel(`1단계 확인 ${index + 1} 이름`).fill(name)
    }
    const pressure = step.getByRole('group', { name: '1단계 확인 1' })
    await pressure.getByLabel('값을 잼').check()
    await pressure.getByLabel('1단계 확인 1 단위').fill('bar')
    await pressure.getByLabel('1단계 확인 1 아래 한계').fill('-0.5')
    await pressure.getByLabel('1단계 확인 1 위 한계').fill('6')
    await step.getByRole('group', { name: '1단계 확인 3' }).getByLabel('꼭 확인').uncheck()
  })
  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: '시작' }).click()
  await expect(task).toContainText('꼭 확인할 것이 2개 남아')
  await expect(task.getByRole('button', { name: '완료' })).toBeDisabled()
  await expect(task).toContainText('-0.5 ~ 6 bar')

  const dialog = page.getByRole('dialog')
  await task.getByRole('button', { name: '압력 값 적기' }).click()
  await dialog.getByLabel('잰 값').fill('많이')
  await dialog.getByRole('button', { name: '적기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('숫자로')
  await dialog.getByLabel('잰 값').fill('6.5')
  await looksRight(page)
  await dialog.getByRole('button', { name: '적기' }).click()
  await expect(task).toContainText('이상 6.5 bar')
  // The service records the answer, and it never arrives.
  await page.route('**/checks', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
  await task.getByRole('button', { name: '외관 맞음' }).click()
  const unsent = page.getByRole('alert', { name: '보내지 못한 기록' })
  await expect(unsent).toContainText('확인 외관 맞음')
  await unsent.getByRole('button', { name: '다시 보내기' }).click()
  await expect(unsent).toBeHidden()
  await expect(task).not.toContainText('남아')
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('checks.png'), fullPage: true })

  await task.getByRole('button', { name: '완료' }).click()
  await dialog.getByRole('button', { name: '양품에 남은 100 모두' }).click()
  await dialog.getByRole('button', { name: '완료' }).click()
  await expect(task.getByText('끝난 작업입니다')).toBeVisible()
  await expect(task.getByRole('button', { name: '외관 맞음' })).toBeHidden()
  await page.getByRole('link', { name: '현황' }).click()
  const wrong = page.getByRole('listitem').filter({ hasText: code }).getByRole('list', { name: /이상$/ })
  await expect(wrong).toContainText('이상 절단 · 압력 6.5 bar · kim')
  await looksRight(page)
  await wrong.getByRole('button', { name: '절단 압력 부적합 올리기' }).click()
  await expect(dialog.getByLabel('무엇이 잘못됐나요?')).toHaveValue('절단 압력 6.5 bar')
  await dialog.getByRole('button', { name: '알리기' }).click()
  await expect(page.getByRole('status')).toContainText(/NCR-\d{4}로 올렸습니다/)
})

test('a problem goes from the floor to a closed nonconformity', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  const code = await makeJob(page, ['절단'])
  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: '문제 알리기' }).click()
  const dialog = page.getByRole('dialog')
  const title = `모서리가 깨짐 ${code}`
  await dialog.getByLabel('무엇이 잘못됐나요?').fill(title)
  // The service records it, and the answer never arrives: pressing again does not make a second one.
  await page.route('**/nonconformities', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
  await dialog.getByRole('button', { name: '알리기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('닿지 않습니다')
  await looksRight(page)
  await dialog.getByRole('button', { name: '알리기' }).click()
  await expect(task.getByRole('status')).toContainText(/NCR-\d{4}로 알렸습니다/)

  await page.getByRole('link', { name: '품질' }).click()
  const ncr = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: new RegExp(title) }) })
  await expect(ncr).toHaveCount(1)
  await expect(ncr).toContainText('번 작업 · 절단')
  await ncr.getByRole('button', { name: '닫기' }).click()
  await dialog.getByRole('button', { name: '부적합 닫기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('닫으려면 원인과')
  await dialog.getByRole('button', { name: '닫기', exact: true }).click()
  await ncr.getByRole('button', { name: '원인과 처리' }).click()
  await dialog.getByLabel('원인').fill('날이 닳음')
  await dialog.getByLabel('제품 처리').selectOption({ label: '재작업' })
  await dialog.getByRole('button', { name: '저장' }).click()
  await ncr.getByRole('button', { name: '조치 더하기' }).click()
  await dialog.getByLabel('무엇을 하나요?').fill('날 교체')
  await dialog.getByLabel('맡은 사람').selectOption({ label: '김공장' })
  await dialog.getByRole('button', { name: '더하기' }).click()
  await expect(ncr).toContainText('지금 것 고치기: 날 교체 · 김공장')
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('ncr.png'), fullPage: true })
  await ncr.getByRole('button', { name: '날 교체 끝냄' }).click()
  await dialog.getByLabel('무엇을 했나요?').fill('새 날로 바꿈')
  await dialog.getByRole('button', { name: '조치 끝냄' }).click()
  await ncr.getByRole('button', { name: '닫기' }).click()
  await dialog.getByRole('button', { name: '부적합 닫기' }).click()
  await expect(ncr).toBeHidden()
  await page.getByRole('button', { name: '닫힘' }).click()
  await ncr.getByRole('button', { name: '효과 확인' }).click()
  await dialog.getByLabel('무엇을 확인했나요?').fill('100개에 없음')
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(ncr).toContainText('효과가 있었습니다. 100개에 없음')
  await page.getByRole('searchbox', { name: '부적합 찾기' }).fill(code.toLowerCase())
  await page.keyboard.press('Enter')
  await expect(page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: /NCR-/ }) })).toHaveCount(1)
})

test('a failed inspection holds its LOT, also when FlowMat is late, and a defect is gathered', async ({ page }, info) => {
  await page.setViewportSize({ width: 1024, height: 768 })
  await page.request.get('http://127.0.0.1:8190/control?down=1')
  await signIn(page)
  await page.getByRole('link', { name: '공정 순서' }).click()
  await page.getByRole('button', { name: 'FlowMat에서 품목 가져오기' }).click()
  await expect(page.getByRole('status')).toBeVisible()
  await page.getByRole('link', { name: '품질' }).click()
  const dialog = page.getByRole('dialog')
  await page.getByRole('button', { name: '검사 기준', exact: true }).click()
  await page.getByRole('button', { name: '기준 더하기' }).click()
  await dialog.getByLabel('품목').selectOption({ label: 'M-2 절삭유' })
  await dialog.getByLabel('무엇을 검사하나요?').fill('농도')
  await dialog.getByLabel('아래 한계').fill('5')
  await dialog.getByLabel('위 한계').fill('4')
  await dialog.getByLabel('단위').fill('%')
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('아래 한계가 위 한계보다 큽니다.')
  await dialog.getByLabel('위 한계').fill('8')
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(page.getByText('5 ~ 8 %')).toBeVisible()

  await page.getByRole('button', { name: '검사', exact: true }).click()
  await page.getByRole('button', { name: '검사 적기' }).click()
  await dialog.getByLabel('품목').selectOption({ label: 'M-2 절삭유' })
  await dialog.getByLabel('LOT', { exact: true }).selectOption({ label: 'OIL-7' })
  await dialog.getByLabel('검사 기준').selectOption({ label: '농도 5 ~ 8 %' })
  await dialog.getByLabel('잰 값').fill('9.5')
  await looksRight(page)
  await dialog.getByRole('button', { name: '적기' }).click()
  const row = page.getByRole('listitem').filter({ hasText: '농도' })
  await expect(row).toContainText('불합격')
  await expect(row).toContainText('LOT 격리 못 보냄')
  const waiting = page.getByRole('alert', { name: '격리되지 않은 LOT' })
  await expect(waiting).toContainText('LOT OIL-7 · 김공장')
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('hold.png') })
  const answered = page.waitForResponse((one) => one.url().endsWith('/send'))
  await waiting.getByRole('button').click()
  expect((await (await answered).json()).data.status).toBe('waiting')
  await expect(waiting.getByRole('button')).toBeEnabled()
  await page.request.get('http://127.0.0.1:8190/control?down=0')
  await waiting.getByRole('button').click()
  await expect(waiting).toBeHidden()
  await page.reload()
  await page.getByRole('button', { name: '검사', exact: true }).click()
  await expect(row).toContainText('LOT 격리됨')

  await page.getByRole('button', { name: '불량', exact: true }).click()
  await page.getByRole('button', { name: '불량 적기' }).click()
  await dialog.getByLabel('품목').selectOption({ label: 'M-1 볼트' })
  await dialog.getByLabel('어떤 불량인가요?').fill('나사산 뭉개짐')
  await dialog.getByLabel('수량').fill('3')
  await dialog.getByRole('button', { name: '적기' }).click()
  await page.getByLabel('나사산 뭉개짐 고르기').check()
  await page.getByRole('button', { name: '고른 1건으로 부적합 올리기' }).click()
  await dialog.getByRole('button', { name: '알리기' }).click()
  await expect(page.getByRole('status')).toContainText(/NCR-\d{4}로 올렸습니다/)
  await expect(page.getByText('불량: 나사산 뭉개짐 3')).toBeVisible()
  await looksRight(page)
  await page.getByRole('button', { name: '불량', exact: true }).click()
  await page.getByRole('button', { name: '나사산 뭉개짐 처리' }).click()
  await dialog.getByLabel('무엇을 했나요?').fill('골라냄')
  await dialog.getByRole('button', { name: '처리함' }).click()
  await expect(page.getByText('처리하지 않은 불량이 없습니다.')).toBeVisible()
})

test('a machine stops and runs again, and a forgotten stop is ended at the right time', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  await page.getByRole('link', { name: '설비' }).click()
  const saw = `톱 ${Date.now()}`
  await page.getByRole('button', { name: '설비 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('설비 이름').fill(saw)
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog).toBeHidden()
  const code = await makeJob(page, ['절단'], saw)

  // At the operator's task: the answer is lost, and pressing again makes no second stop.
  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: `${saw} 정지` }).click()
  await dialog.getByLabel('메모').fill('날이 걸림')
  await page.route('**/equipment-stops', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('닿지 않습니다')
  await looksRight(page)
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  await expect(task).toContainText(`${saw} 정지 중`)
  await expect(task).toContainText('날이 걸림 · 김공장')
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('stop.png'), fullPage: true })
  await task.getByRole('button', { name: `${saw} 다시 돌아감` }).click()
  await dialog.getByRole('button', { name: '정지 끝내기' }).click()
  await expect(task.getByRole('button', { name: `${saw} 정지` })).toBeVisible()

  // Two days ago it stopped at 9 and nobody said when it ran again.
  await page.getByRole('link', { name: '설비' }).click()
  const row = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: new RegExp(saw) }) })
  const day = await page.evaluate(() => new Date(Date.now() - 2 * 86_400_000).toLocaleDateString('sv-SE'))
  await row.getByRole('button', { name: `${saw} 정지` }).click()
  await dialog.getByText('지금이 아니면 시각 적기').click()
  await dialog.getByLabel('멈춘 때').fill(`${day}T09:00`)
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  // It would run over the stop of today.
  await expect(dialog.getByRole('alert')).toContainText('겹칩니다')
  await dialog.getByLabel('다시 돌아간 때').fill(`${day}T10:30`)
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  await expect(row).toContainText('최근 7일 정지 2번, 1시간 30분')
  await row.getByRole('button', { name: '시간과 정지' }).click()
  await row.getByRole('button', { name: /정지 취소$/ }).first().click()
  await dialog.getByLabel('까닭').fill('연습')
  await dialog.getByRole('button', { name: '정지 취소' }).click()
  await expect(row).toContainText('취소됨(김공장: 연습)')
  await row.getByRole('button', { name: `${saw} 정지` }).click()
  await dialog.getByText('지금이 아니면 시각 적기').click()
  await dialog.getByLabel('멈춘 때').fill(`${day}T13:00`)
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  await expect(row).toContainText('오래됐습니다')
  await looksRight(page)
  await row.getByRole('button', { name: `${saw} 다시 돌아감` }).click()
  await dialog.getByLabel('다른 때 끝났으면').fill(`${day}T12:00`)
  await dialog.getByRole('button', { name: '정지 끝내기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('뒤여야')
  await dialog.getByLabel('다른 때 끝났으면').fill(`${day}T14:00`)
  await dialog.getByRole('button', { name: '정지 끝내기' }).click()
  await expect(row).toContainText('최근 7일 정지 2번, 2시간 30분')
  await expect(row).toContainText('교대가 없어 밤까지 셈')
  await page.getByRole('link', { name: '사유' }).click()
  await expect(page.getByRole('region', { name: '설비 정지' })).toContainText('교대가 정해지지 않아 밤과 쉬는 시간까지 센 것이')
  await looksRight(page)
})

for (const [name, width, height, dark] of [['phone', 390, 844, false], ['tablet', 1024, 768, true]] as const) {
  test(`a machine is checked before work on a ${name}, and what was wrong stays on the board until something was done`, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await signIn(page)
    if (dark) await page.getByRole('button', { name: '어둡게' }).click()
    const press = `프레스 ${Date.now()}`
    await page.getByRole('link', { name: '설비' }).click()
    await page.getByRole('button', { name: '설비 더하기' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('설비 이름').fill(press)
    await dialog.getByRole('button', { name: '저장' }).click()
    await expect(dialog).toBeHidden()

    await page.getByRole('link', { name: '점검' }).click()
    const card = page.getByRole('listitem', { name: press })
    await expect(card).toContainText('목록 없음')
    await card.getByRole('button', { name: '점검 목록' }).click()
    for (const index of [1, 2]) {
      await dialog.getByRole('button', { name: '점검 더하기' }).click()
      await dialog.getByLabel(`${index}번째 점검`, { exact: true }).fill(['안전 덮개가 닫히나요?', '유압'][index - 1]!)
    }
    await dialog.getByLabel('2번째 값을 잼').check()
    await dialog.getByRole('button', { name: '저장' }).click()
    await expect(dialog.getByRole('alert')).toContainText('한계를 하나 이상')
    await dialog.getByLabel('2번째 아래 한계').fill('4')
    await dialog.getByLabel('2번째 위 한계').fill('6')
    await dialog.getByLabel('2번째 단위').fill('bar')
    await looksRight(page)
    await dialog.getByRole('button', { name: '저장' }).click()
    await expect(card).toContainText('아직 안 함')
    await page.getByRole('link', { name: '작업', exact: true }).click()
    await expect(page.getByText('오늘 점검하지 않은 설비:')).toContainText(press)
    await looksRight(page)
    await page.getByRole('link', { name: '점검하기' }).click()

    // Nothing is good before it is answered, and a lost answer makes no second check.
    await card.getByRole('button', { name: '점검하기' }).click()
    await dialog.getByRole('button', { name: '안전 덮개가 닫히나요? 이상' }).click()
    await dialog.getByLabel('안전 덮개가 닫히나요? 메모').fill('경첩이 헐거움')
    await dialog.getByRole('button', { name: '남은 것 1개' }).click()
    await expect(dialog.getByRole('alert')).toContainText('유압')
    await dialog.getByLabel('유압 값 (bar)').fill('6.5')
    await expect(dialog).toContainText('한계를 벗어났습니다')
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('check.png') })
    await page.route('**/sheets', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
    await dialog.getByRole('button', { name: '점검 적기' }).click()
    await expect(dialog.getByRole('alert')).toContainText('닿지 않습니다')
    await dialog.getByRole('button', { name: '점검 적기' }).click()
    await expect(card).toContainText('점검함')

    // The gauge was read wrongly: the first answer stays in sight.
    await card.getByText('이상 2개').click()
    await card.getByRole('button', { name: '유압 답 고치기' }).click()
    await dialog.getByLabel('맞는 값').fill('5.6')
    await dialog.getByLabel('고치는 까닭').fill('눈금을 잘못 읽음')
    await dialog.getByRole('button', { name: '고치기' }).click()
    await expect(card).toContainText('5.6 bar · 김공장 고침, 전에는 6.5 (눈금을 잘못 읽음)')

    await page.getByRole('link', { name: '현황' }).click()
    const wrong = page.getByRole('region', { name: '점검에서 나온 이상' })
    await expect(wrong).toContainText(`${press} 안전 덮개가 닫히나요? · 경첩이 헐거움`)
    await expect(wrong.getByRole('listitem').filter({ hasText: press })).toHaveCount(1)
    await looksRight(page)
    await wrong.getByRole('button', { name: `${press} 안전 덮개가 닫히나요? 한 일 적기` }).click()
    await dialog.getByLabel('무엇을 했나요?').fill('경첩을 조임')
    await dialog.getByRole('button', { name: '적기' }).click()
    await expect(page.getByText(press)).toHaveCount(0)

    await page.getByRole('link', { name: '점검' }).click()
    await card.getByRole('button', { name: '한 달 보기' }).click()
    const sheet = page.getByRole('region', { name: '점검표' })
    await expect(sheet.getByRole('cell', { name: '5.6*' })).toBeVisible()
    await expect(sheet).toContainText('한 일: 경첩을 조임 (김공장')
    await expect(sheet).toContainText('김공장 고침, 전에는 6.5 (눈금을 잘못 읽음)')
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('month.png'), fullPage: true })
  })
}

test('a month of twenty questions prints on one page, also with a remark on every day', async ({ page }, info) => {
  await signIn(page)
  const press = `선반 ${Date.now()}`
  await page.getByRole('link', { name: '설비' }).click()
  await page.getByRole('button', { name: '설비 더하기' }).click()
  await page.getByRole('dialog').getByLabel('설비 이름').fill(press)
  await page.getByRole('dialog').getByRole('button', { name: '저장' }).click()
  const items = Array.from({ length: 20 }, (_, index) => ({ itemId: `i${index}`, itemNo: index + 1, question: `${index + 1}번 윤활유와 덮개 상태`, measured: index % 4 === 0, unit: index % 4 === 0 ? 'bar' : null, lowerLimit: index % 4 === 0 ? 4 : null, upperLimit: index % 4 === 0 ? 6 : null }))
  const days = Array.from({ length: 31 }, (_, index) => {
    const day = `2026-12-${String(index + 1).padStart(2, '0')}`
    const answers = items.map((one) => ({
      answerId: `${day}${one.itemId}`, itemId: one.itemId, value: one.measured ? 5.25 : null, passed: one.itemNo !== 2, note: one.itemNo === 2 ? '조금 샘' : null, answeredBy: 'kim', answeredAt: `${day}T00:00:00Z`,
      replacesId: null, replaceReason: null, replaced: false, fix: one.itemNo === 2 ? { done: '닦고 다시 채움', doneBy: 'kim', doneAt: `${day}T01:00:00Z` } : null,
    }))
    return { day, state: 'done', sheet: { sheetId: day, equipmentId: 'm', day, listId: 'l', checkedBy: 'kim', checkedAt: `${day}T00:00:00Z`, answers } }
  })
  await page.route('**/month?**', (route) => route.fulfill({ json: { success: true, message: null, data: {
    equipmentId: 'm', equipmentName: press, month: new URL(route.request().url()).searchParams.get('month'), lists: [{ listId: 'l', versionNo: 1, effectiveFrom: '2026-01-01', createdBy: 'kim', items }], days,
  } } }))
  await page.getByRole('link', { name: '점검' }).click()
  await page.getByRole('listitem', { name: press }).getByRole('button', { name: '한 달 보기' }).click()
  await expect(page.getByRole('region', { name: '점검표' })).toContainText('점검함 31일')
  const pdf = await page.pdf({ path: info.outputPath('month.pdf'), preferCSSPageSize: true })
  expect(pdf.toString('latin1').match(/\/Type\s*\/Page\b/g)).toHaveLength(1)
})

for (const [name, width, height, dark] of [['phone', 390, 844, false], ['tablet', 1024, 768, true]] as const) {
  test(`a foreman puts the work of a machine in order on a ${name}, and the operator sees what is next`, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await signIn(page)
    if (dark) await page.getByRole('button', { name: '어둡게' }).click()
    const press = `절곡기 ${Date.now()}`
    await page.getByRole('link', { name: '설비' }).click()
    await page.getByRole('button', { name: '설비 더하기' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('설비 이름').fill(press)
    await dialog.getByRole('button', { name: '저장' }).click()
    await expect(dialog).toBeHidden()
    const first = await makeJob(page, ['절단'], press)
    const second = await makeJob(page, ['절단'], press)
    const order = page.getByRole('listitem', { name: `${press} 순서` })
    const lines = order.getByRole('listitem')
    await expect(lines.nth(0)).toContainText(first)
    await expect(order).toContainText('아직 정하지 않아')

    // Someone else was first: their order stays, and this one says so.
    await order.getByRole('button', { name: `${press} 순서 바꾸기` }).click()
    await dialog.getByRole('button', { name: new RegExp(`${second} 절단 위로`) }).click()
    await expect(dialog.getByRole('listitem').first()).toContainText(second)
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('order.png') })
    await page.route('**/machine-orders/*', (route) => route.fulfill({ status: 409, json: { success: false, data: null, message: '다른 사람이 먼저 순서를 바꿨습니다. 지금 순서를 보고 다시 정하세요.' } }), { times: 1 })
    await dialog.getByRole('button', { name: '이 순서로 저장' }).click()
    await expect(dialog.getByRole('alert')).toContainText('먼저 순서를 바꿨습니다')
    // And an answer that is lost is asked for again without another change.
    await page.route('**/machine-orders/*', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
    await dialog.getByRole('button', { name: '이 순서로 저장' }).click()
    await expect(dialog.getByRole('alert')).toContainText('닿지 않습니다')
    await dialog.getByRole('button', { name: '이 순서로 저장' }).click()
    await expect(dialog).toBeHidden()
    await expect(lines.nth(0)).toContainText(second)
    await expect(order).toContainText('김공장')
    await looksRight(page)

    await page.getByRole('link', { name: '작업', exact: true }).click()
    const tasks = page.getByRole('region', { name: '오늘의 작업' })
    await expect(tasks.getByRole('button', { name: new RegExp(second) })).toContainText('다음')
    await expect(tasks.getByRole('button', { name: new RegExp(first) })).not.toContainText('다음')
    // Another one may be taken, and the foreman sees it.
    const task = await openTask(page, first, '절단')
    await expect(task).toContainText(`${second} 절단입니다. 이 작업을 먼저 해도 됩니다`)
    await looksRight(page)
    await task.getByRole('button', { name: '시작' }).click()
    await expect(task.getByText('하는 중')).toBeVisible()
    await page.getByRole('link', { name: '현황' }).click()
    await expect(lines.filter({ hasText: first })).toContainText('앞의 것보다 먼저 하는 중')
    await looksRight(page)
  })
}

for (const [name, width, height, dark] of [['phone', 390, 844, false], ['tablet', 1024, 768, true]] as const) {
  test(`help is called with one press and answered on a ${name}`, async ({ page, browser }, info) => {
    await page.setViewportSize({ width, height })
    await signIn(page, 'lee')
    if (dark) await page.getByRole('button', { name: '어둡게' }).click()
    const press = `사출기 ${Date.now()}`
    await page.getByRole('link', { name: '설비' }).click()
    await page.getByRole('button', { name: '설비 더하기' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('설비 이름').fill(press)
    await dialog.getByRole('button', { name: '저장' }).click()
    await expect(dialog).toBeHidden()
    const bar = page.getByRole('region', { name: `${press} 도움 부르기` })

    // The foreman's board, on another terminal, with the sound on.
    const board = await (await browser.newContext({ locale: 'ko-KR', timezoneId: 'Asia/Seoul', viewport: { width, height } })).newPage()
    await board.addInitScript(() => {
      const start = OscillatorNode.prototype.start
      Object.assign(window, { tones: 0 })
      OscillatorNode.prototype.start = function (...when) { (window as unknown as { tones: number }).tones++; return start.apply(this, when) }
    })
    const tones = () => board.evaluate(() => (window as unknown as { tones: number }).tones)
    await signIn(board)
    await board.getByRole('link', { name: '현황' }).click()
    const waiting = board.getByRole('region', { name: '도움을 기다리는 곳' })
    await expect(waiting).toBeVisible()
    expect(await tones()).toBe(0)
    await waiting.getByRole('button', { name: '새로 부르면 소리 내기' }).click()
    expect(await tones()).toBe(2)

    // The answer is lost, and the same press again makes no second call.
    await bar.getByLabel('부를 때 메모').fill('원료 떨어짐')
    await page.route('**/help-calls', async (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      await route.fetch()
      return route.abort()
    })
    await bar.getByRole('button', { name: '자재 부르기' }).click()
    await expect(bar.getByRole('alert')).toContainText('닿지 않습니다')
    await page.unrouteAll()
    await expect(bar).toContainText('자재 부름')
    await bar.getByRole('button', { name: '자재 부르기' }).click()
    await expect(bar.getByLabel('부를 때 메모')).toHaveValue('')
    await bar.getByRole('button', { name: '자재 부르기' }).click()
    await expect(bar).toContainText('lee이(가) 이미 불렀습니다')
    await expect(bar.getByText('자재 부름')).toHaveCount(1)
    await expect(bar).toContainText('아직 아무도 답하지 않음')
    await looksRight(page)
    await page.screenshot({ path: info.outputPath('call.png') })

    // Calling stopped nothing; that is a second press.
    await expect(bar.getByText('설비가 서 있나요?')).toBeVisible()
    await bar.getByRole('button', { name: '정지도 적기' }).click()
    await dialog.getByRole('button', { name: '정지 적기' }).click()
    await expect(page.getByText(`${press} 정지 중`)).toBeVisible()
    await expect(bar.getByText('설비가 서 있나요?')).toBeHidden()

    const line = waiting.getByRole('listitem').filter({ hasText: press })
    // As when someone comes back to the screen: it reads at once.
    const look = (one: Page) => one.evaluate(() => document.dispatchEvent(new Event('visibilitychange')))
    await look(board)
    await expect(line).toContainText('원료 떨어짐')
    await expect.poll(tones).toBe(4)
    await looksRight(board)
    await board.screenshot({ path: info.outputPath('board.png') })

    // Without a connection old calls are not shown as if they were current.
    await board.route('**/help-calls?**', (route) => route.abort())
    await look(board)
    await expect(waiting).toContainText('연결이 끊겨 지금 누가 부르는지 알 수 없습니다')
    await expect(line).toHaveCount(0)
    await looksRight(board)
    await board.unrouteAll()
    await look(board)
    await expect(line).toBeVisible()
    // It was known before, so it makes no sound again.
    expect(await tones()).toBe(4)

    // Nor is an empty panel shown when nothing could be read at all.
    await board.route('**/help-calls?**', (route) => route.abort())
    await board.reload()
    await expect(waiting).toContainText('아직 누가 부르는지 읽지 못해 모릅니다')
    await board.unrouteAll()
    await look(board)

    await line.getByRole('button', { name: '가는 중' }).click()
    await expect(line).toContainText('김공장 가는 중')
    await look(page)
    await expect(bar).toContainText('김공장 가는 중')
    await line.getByRole('button', { name: '끝냄' }).click()
    await board.getByRole('dialog').getByLabel('무엇을 했나요?').fill('원료를 채움')
    await board.getByRole('dialog').getByRole('button', { name: '끝냄' }).click()
    await expect(line).toHaveCount(0)
    await waiting.getByText('이번 주에 답하는 데 걸린 시간').click()
    await expect(waiting.getByRole('row').filter({ hasText: press })).toContainText('1번—')
    await looksRight(board)
    await board.context().close()

    // And one the caller takes back.
    await look(page)
    await expect(bar).not.toContainText('자재 부름')
    await bar.getByRole('button', { name: '정비 부르기' }).click()
    await bar.getByRole('button', { name: '정비 부른 것 취소' }).click()
    await expect(bar).not.toContainText('정비 부름')
  })
}

test('a shift is handed over and confirmed, and stays as it was', async ({ page, browser }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page, 'lee')
  const press = `선별기 ${Date.now()}`
  await page.getByRole('link', { name: '설비' }).click()
  await page.getByRole('button', { name: '설비 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('설비 이름').fill(press)
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog).toBeHidden()
  await page.getByRole('button', { name: `${press} 정지` }).click()
  await dialog.getByLabel('메모').fill('센서 고장')
  await dialog.getByRole('button', { name: '정지 적기' }).click()
  await expect(page.getByText(`${press} 정지 중`)).toBeVisible()

  await page.getByRole('link', { name: '인계' }).click()
  const live = page.getByRole('region', { name: '지금의 모습' })
  await expect(live).toContainText('인계 없음')
  await expect(live.getByRole('listitem').filter({ hasText: press })).toContainText('센서 고장')
  await looksRight(page)
  await live.getByRole('button', { name: '이대로 넘기기' }).click()
  await dialog.getByLabel('남길 말').fill('센서는 내일 옴')
  await looksRight(page)
  // The answer is lost, and the same press again is the same handover.
  await page.route('**/handovers', async (route) => { await route.fetch(); await route.abort() }, { times: 1 })
  await dialog.getByRole('button', { name: '넘기기' }).click()
  await expect(dialog.getByRole('alert')).toContainText('닿지 않습니다')
  await dialog.getByRole('button', { name: '넘기기' }).click()
  const handed = page.getByRole('region', { name: '넘긴 내용' })
  await expect(handed).toContainText('센서는 내일 옴')
  await expect(handed).toContainText('반장이 한 명이면 스스로 확인해도 됩니다')

  // Each line leads to its place, where the machine runs again.
  await handed.getByRole('link', { name: press }).click()
  await page.getByRole('button', { name: `${press} 다시 돌아감` }).click()
  await dialog.getByRole('button', { name: '정지 끝내기' }).click()
  await expect(page.getByText(`${press} 정지 중`)).toBeHidden()

  // The next foreman opens the page and finds what waits for them.
  const next = await (await browser.newContext({ locale: 'ko-KR', timezoneId: 'Asia/Seoul', viewport: { width: 1024, height: 768 } })).newPage()
  await signIn(next)
  await next.getByRole('button', { name: '어둡게' }).click()
  await next.getByRole('link', { name: '인계' }).click()
  const theirs = next.getByRole('region', { name: '넘긴 내용' })
  await expect(theirs.getByRole('listitem').filter({ hasText: press })).toContainText('센서 고장')
  await expect(next.getByRole('region', { name: '넘긴 뒤에 달라진 것' })).toContainText(`서 있는 설비: ${press}`)
  await theirs.getByRole('button', { name: '덧붙이기' }).click()
  await next.getByRole('dialog').getByLabel('덧붙일 말').fill('센서를 바꿔 다시 돌림')
  await next.getByRole('dialog').getByRole('button', { name: '덧붙이기' }).click()
  await expect(theirs).toContainText('센서를 바꿔 다시 돌림 · 김공장')
  await theirs.getByRole('button', { name: '읽고 확인함' }).click()
  await expect(theirs).toContainText('확인함 김공장')
  await looksRight(next)
  await next.screenshot({ path: info.outputPath('handover.png'), fullPage: true })
  await next.context().close()
  await page.getByRole('link', { name: '인계' }).click()
  await page.getByLabel('교대').selectOption({ index: 0 })
  await expect(handed).toContainText('확인함 김공장')
  await looksRight(page)
})

test('a handover of forty lines prints on one page', async ({ page }, info) => {
  await signIn(page)
  const kinds = ['standing', 'call', 'job', 'check_wrong', 'check_undone']
  const lines = Array.from({ length: 40 }, (_, index) => ({
    key: `k${index}`, kind: kinds[index % 5], title: `사출기 ${index + 1}호`, detail: '절단 하는 중 40/100, 조립 멈춤 10/100, 포장 대기 0/100 (불량 3)', since: '2026-12-31T05:00:00Z', by: 'kim', goes: null,
  }))
  const shift = { day: '2026-12-31', start: '2026-12-31T20:00:00+09:00', end: '2027-01-01T08:00:00+09:00', wholeDay: false, state: 'confirmed', handedBy: 'kim' }
  await page.route('**/handovers?**', (route) => route.fulfill({ json: { success: true, message: null, data: {
    shifts: [shift], shift, live: [], open: false, changes: { gone: lines, added: [], changed: [] },
    handover: { handoverId: 'h', handedBy: 'kim', handedAt: shift.end, note: '금형은 오전에 옵니다.\n3호기는 쓰지 마세요.', lines, confirmedBy: 'kim', confirmedAt: shift.end,
      notes: [{ noteId: 'n', note: '금형은 오후로 미뤄졌습니다.', addedBy: 'kim', addedAt: shift.end }] },
  } } }))
  await page.getByRole('link', { name: '인계' }).click()
  await expect(page.getByRole('region', { name: '넘긴 내용' })).toContainText('스스로 확인했습니다')
  await expect(page.getByRole('heading', { name: /20:00~08:00/ })).toBeVisible()
  const pdf = await page.pdf({ path: info.outputPath('handover.pdf'), preferCSSPageSize: true })
  expect(pdf.toString('latin1').match(/\/Type\s*\/Page\b/g)).toHaveLength(1)
})

test('the foreman sees where the time of a machine went, and what keeps a rate from being known', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page)
  const press = `프레스 ${Date.now()}`
  await page.getByRole('link', { name: '설비' }).click()
  await page.getByRole('button', { name: '설비 더하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('설비 이름').fill(press)
  await dialog.getByRole('button', { name: '저장' }).click()
  await expect(dialog).toBeHidden()
  const code = await makeJob(page, ['절단'], press)
  const task = await openTask(page, code, '절단')
  await task.getByRole('button', { name: '시작' }).click()
  await expect(task.getByText('하는 중')).toBeVisible()
  // Time is counted in whole seconds.
  await page.waitForTimeout(1_500)

  await page.getByRole('link', { name: '가동' }).click()
  await expect(page.getByRole('region', { name: '어제 가장 많이 놓친 시간' })).toContainText(press)
  const card = page.getByRole('article', { name: press })
  await expect(card).toContainText('계획 시간 모름')
  await page.getByLabel('기간').selectOption('오늘')
  // Nothing is made up: no shifts, no quantity, so no rates but what to enter instead.
  await expect(card).toContainText('교대가 없어 계획 시간을 모릅니다')
  await expect(card).toContainText(/적은 수량이 없어 성능을 모릅니다: \d+번 절단/)
  await expect(card.getByText('—')).toHaveCount(4)
  await looksRight(page)

  // A machine with shifts; days that are over cannot be worked on here, so the answer is made up.
  await page.getByRole('link', { name: '작업', exact: true }).click()
  await page.route('**/machine-days?**', async (route) => {
    const answer = await (await route.fetch()).json()
    const figures = {
      plannedMinutes: 480, maintenanceMinutes: 30, runMinutes: 300, outsideMinutes: 120, unconfirmedMinutes: 60, clockRunMinutes: 0, datesWithoutShifts: 0,
      standing: [{ kind: 'stop', reason: '고장', times: 2, minutes: 120, clockMinutes: 0 }, { kind: 'none', reason: null, times: 1, minutes: 60, clockMinutes: 0 }],
      made: [{ unit: 'EA', good: 180, defect: 20 }], workedMinutes: 420, standardMinutes: 315,
      availability: 0.625, performance: 0.75, quality: 0.9, oee: 0.4219, missing: [], leftOn: ['7번 절단'],
    }
    answer.data = {
      withoutMachine: 1, machines: [{ equipmentId: 'm', equipmentName: press, total: figures, days: [{ day: '2026-05-04', figures }, { day: '2026-05-05', figures }] }],
      losses: [{ equipmentId: 'm', equipmentName: press, kind: 'stop', reason: '고장', times: 2, minutes: 120 }, { equipmentId: 'm', equipmentName: press, kind: 'slow', reason: null, times: 0, minutes: 75 }],
    }
    await route.fulfill({ json: answer })
  })
  await page.getByRole('link', { name: '가동' }).click()
  await expect(page.getByRole('region', { name: '이번 주 가장 많이 놓친 시간' }).getByRole('listitem').first()).toContainText('설비 정지: 고장2시간 0분')
  await expect(card).toContainText('42.2%')
  await expect(card).toContainText('아무도 누르지 않은 작업이 있습니다: 7번 절단')
  await expect(card).toContainText('돌아간 5시간 0분 ÷ 계획 8시간 0분')
  await expect(card).toContainText('기준 5시간 15분 ÷ 작업 7시간 0분')
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('machine-day-phone.png'), fullPage: true })
  await page.setViewportSize({ width: 1024, height: 768 })
  await page.getByRole('button', { name: '어둡게' }).click()
  await looksRight(page)
  await page.screenshot({ path: info.outputPath('machine-day-tablet.png'), fullPage: true })
})
