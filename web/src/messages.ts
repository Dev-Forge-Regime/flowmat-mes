/** The equipment and workforce services answer in English, as in FlowMat (docs/equipment.md). What people can meet on these screens, in Korean. */
const KOREAN: [RegExp, string][] = [
  [/^Equipment code already exists/, '같은 설비 코드가 이미 있습니다.'],
  [/^Already clocked in/, '이미 출근해 있습니다. 먼저 퇴근을 적으세요.'],
  [/^requestId already belongs/, '이 기록은 이미 적혔습니다. 창을 닫고 목록을 확인하세요.'],
  [/^This overlaps attendance/, '이미 적힌 출퇴근과 시간이 겹칩니다.'],
  [/already clocked out/, '이미 퇴근했습니다.'],
  [/^This attendance was/, '이미 취소된 출퇴근입니다.'],
  [/cannot be in the future/, '아직 오지 않은 시각은 적을 수 없습니다.'],
  [/at most 24 hours/, '한 번에 24시간까지 적을 수 있습니다. 날을 나눠 적으세요.'],
  [/^Only the project owner or the worker/, '프로젝트 소유자와 본인만 할 수 있습니다.'],
  [/not a worker of this project|not in the project/, '이 프로젝트에 있는 사람이 아닙니다.'],
  [/^lastDay must not/, '마지막 날이 첫날보다 앞설 수 없습니다.'],
  [/^Days off can span/, '쉬는 날은 한 번에 1년까지 더할 수 있습니다.'],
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
