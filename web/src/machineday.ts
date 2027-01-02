import type { LossKind, MachineFigures, MissingFigure } from './api'

const KIND: Record<LossKind, string> = {
  stop: '설비 정지', breakdown: '고장 (계획된 정지에 적음)', pause: '작업 멈춤', none: '기록 없음', slow: '기준 시간보다 느림', defect: '불량을 만든 시간',
}

/** What the planned time went to, in words. */
export function lossName(kind: LossKind, reason: string | null): string {
  if (kind === 'stop' || kind === 'pause') return `${KIND[kind]}: ${reason ?? '사유 없음'}`
  return KIND[kind]
}

/** A rate as a percentage, or a dash where it is not known. One above 100 % is shown as it is. */
export function percent(rate: number | null): string {
  return rate === null ? '—' : `${(rate * 100).toLocaleString('ko-KR', { maximumFractionDigits: 1 })}%`
}

const some = (steps: string[]) => steps.slice(0, 5).join(', ') + (steps.length > 5 ? ` 외 ${steps.length - 5}개` : '')

const MISSING: Record<MissingFigure['kind'], (steps: string) => string | null> = {
  no_shifts: () => '교대가 없어 계획 시간을 모릅니다. 설비 화면의 "시간과 정지"에서 교대를 넣으면 그날부터 나옵니다.',
  day_off: () => '계획한 시간이 없는 날입니다.',
  not_yet: () => '아직 교대가 시작되지 않았습니다.',
  not_run: () => '작업한 시간이 없어 성능을 모릅니다.',
  nothing_made: () => '적은 수량이 없어 품질과 성능을 모릅니다.',
  mixed_units: () => '단위가 다른 품목이 섞여 수량을 더할 수 없고, 그래서 품질을 모릅니다. 품목마다 단위가 같은 날로 보세요.',
  no_standard: (steps) => `작업 시간(표준)이 없어 성능을 모릅니다: ${steps}. 공정 순서에서 새 개정을 만들어 작업 시간을 넣으세요. 그 뒤에 만든 작업부터 나옵니다.`,
  no_quantity: (steps) => `작업했지만 이 기간에 적은 수량이 없어 성능을 모릅니다: ${steps}. 교대가 끝날 때 수량을 적으세요.`,
  no_work: (steps) => `이 기간에 작업하지 않고 수량만 적어 성능을 모릅니다: ${steps}. 만든 날까지 넣어 더 긴 기간으로 보세요.`,
}

/** Why a figure is missing and what to enter, and what was left out of the figures shown. */
export function notes(of: MachineFigures): string[] {
  const silent = of.missing.some((one) => one.kind === 'no_quantity')
  return [
    // Steps without a quantity say it better than "nothing was written".
    ...of.missing.filter((one) => !(silent && one.kind === 'nothing_made')).map((one) => MISSING[one.kind](some(one.steps))),
    of.plannedMinutes !== null && of.datesWithoutShifts > 0 ? `교대가 없던 ${of.datesWithoutShifts}일은 가동률에서 뺐습니다.` : null,
    of.leftOn.length > 0 ? `교대 밖에 시작해 네 시간 넘게 아무도 누르지 않은 작업이 있습니다: ${some(of.leftOn)}. 일한 시간으로 셌습니다. 멈춤을 빠뜨린 것이면 실제보다 길게 나온 것입니다.` : null,
    of.performance !== null && of.performance > 1 ? '기준 시간보다 빠릅니다. 공정 순서의 작업 시간이 맞는지, 수량을 다른 날에 적지 않았는지 보세요.' : null,
  ].filter((one) => one !== null)
}

/** The dates of a choice of days, as yyyy-mm-dd; the week begins on Monday. */
export function daysOf(choice: string, today: string): [string, string] {
  const shift = (day: string, by: number) => {
    const at = new Date(`${day}T00:00:00Z`)
    at.setUTCDate(at.getUTCDate() + by)
    return at.toISOString().slice(0, 10)
  }
  const monday = shift(today, -((new Date(`${today}T00:00:00Z`).getUTCDay() + 6) % 7))
  const first = `${today.slice(0, 7)}-01`
  switch (choice) {
    case 'today': return [today, today]
    case 'yesterday': return [shift(today, -1), shift(today, -1)]
    case 'week': return [monday, today]
    case 'last-week': return [shift(monday, -7), shift(monday, -1)]
    case 'month': return [first, today]
    case 'last-month': return [`${shift(first, -1).slice(0, 7)}-01`, shift(first, -1)]
    default: return [choice, choice]
  }
}
