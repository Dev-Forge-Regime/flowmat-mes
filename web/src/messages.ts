/** The equipment service answers in English, as in FlowMat (docs/equipment.md). What people can meet on these screens, in Korean. */
const KOREAN: [RegExp, string][] = [
  [/^Equipment code already exists/, '같은 설비 코드가 이미 있습니다.'],
  [/overlap/i, '교대 시간이 서로 겹칩니다.'],
  [/workDays|work day/i, '일하는 요일을 하나 이상 고르세요.'],
  [/endsAt|must be after|ends? after/i, '끝나는 때가 시작하는 때보다 뒤여야 합니다.'],
  [/capacityPerHour/, '시간당 생산량은 0 이상, 소수 4자리까지입니다.'],
  [/^You do not have permission/, '권한이 없습니다.'],
]

export function inKorean(message: string): string {
  if (/[가-힣]/.test(message)) return message
  return KOREAN.find(([pattern]) => pattern.test(message))?.[1] ?? `입력한 값을 확인하세요. (${message})`
}
