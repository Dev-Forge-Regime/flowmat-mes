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
  await press.getByRole('button', { name: '일하는 시간' }).click()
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
  for (const kind of ['멈춤', '불량']) {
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
  await expect(page.getByRole('listitem').filter({ hasText: code }).getByRole('list', { name: /이상$/ })).toHaveText('이상 절단 · 압력 6.5 bar · kim')
  await looksRight(page)
})
