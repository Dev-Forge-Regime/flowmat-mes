/** The equipment, workforce and quality services answer in English, as in FlowMat (docs/equipment.md). What people can meet on these screens, in Korean. */
const KOREAN: [RegExp, string][] = [
  [/^Before closing/, '닫으려면 원인과 제품 처리를 적고, 끝난 조치가 하나 이상 있고, 열린 조치가 없어야 합니다.'],
  [/already on NCR-/, '이미 다른 부적합에 들어 있는 불량입니다.'],
  [/^NCR-\d+ (is|was)/, '다른 사람이 먼저 처리했습니다. 다시 읽어 확인하세요.'],
  [/^Action \d+ is already/, '이미 끝났거나 취소한 조치입니다.'],
  [/defect was already resolved/, '이미 처리한 불량입니다.'],
  [/already has a .* standard/, '같은 품목에 같은 검사 기준이 이미 있습니다.'],
  [/standard is inactive/, '쓰지 않는 검사 기준입니다.'],
  [/lower limit .*above/, '아래 한계가 위 한계보다 큽니다.'],
  [/must fit 10 integer digits/, '숫자는 정수 10자리, 소수 4자리까지입니다.'],
  [/neither made nor used by job/, '고른 작업이 만들거나 쓰는 품목이 아닙니다.'],
  [/^The check date/, '확인할 날은 오늘이거나 그 뒤여야 합니다.'],
  [/^The item was not found/, '이 서비스에 없는 품목입니다. 공정 순서 화면에서 FlowMat의 품목을 가져오세요.'],
  [/has no stock record/, 'FlowMat에 이 LOT의 재고가 없습니다.'],
  [/stock is (closed|quarantined)|already quarantined/, 'FlowMat에서 이미 닫았거나 묶은 LOT입니다.'],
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
