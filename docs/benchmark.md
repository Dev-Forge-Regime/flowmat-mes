# 벤치마킹: 널리 쓰는 MES와 FlowMat의 제조 기능

작성일: 2027-01-01. 링크를 본 날짜도 모두 2027-01-01이다.

목적은 이 저장소에서 무엇을 어떤 순서로 만들지 정하는 것이다. 기준은 하나다. **한국의 작은 공장에서 반장과 작업자가 날마다 쓰는 일인가.**

## 근거와 한계

- 공개된 제품 소개와 도움말만 봤다. 가입하거나 시험판을 쓰지 않았고, 화면·문구·코드를 가져오지 않았다.
- **원문 페이지를 직접 열지 못했다.** 작업 환경의 네트워크가 제품 사이트를 막아, 공개 검색이 보여 주는 그 페이지의 발췌로만 확인했다. 그래서 아래의 사실은 "발췌에 그렇게 적혀 있다"까지다. 발췌에 없던 것을 "그 제품에 없다"고 쓰지 않는다.
- 제조사의 소개 글은 제조사의 주장이다. 판과 요금제에 따라 다를 수 있다. 실제로 써 보고 확인한 것은 하나도 없다.
- 반장·작업자를 인터뷰하지 않았다. 순서는 아래 비교와 FlowMat 코드에서 끌어낸 판단이고, 첫 파일럿에서 고친다.

## 고른 제품

| 제품 | 고른 까닭 |
|---|---|
| Siemens Opcenter Execution Discrete | 큰 제조사용 MES의 대표. Routing과 부적합의 깊이를 본다 |
| Tulip | 현장 단말의 화면을 중심에 둔다. 작업자 화면과 판 승인을 본다 |
| Plex MES(Rockwell) | 작업장 단말, 검사 강제, 불량 사유가 한 흐름이다 |
| Odoo Shop Floor(더함) | 앞의 셋은 작은 공장보다 큰 고객을 향한다. 작은 회사가 쓰는 태블릿 화면의 예가 필요해 넷째로 더했다. 셋 가운데 바꾼 것은 없다 |

## 제품들이 하는 일

### Siemens Opcenter Execution Discrete

- 공정 구조를 여러 층으로 두고, 한 공정 안에 대체 작업 경로와 우선 경로를 둔다. 작업자 첫 화면도 이때 들어갔다([3.0 소개](https://blogs.sw.siemens.com/opcenter/the-chief-innovations-in-siemens-opcenter-execution-discrete-3-0/)).
- 단말에서 작업을 시작·멈춤·완료하고, 그 자리에서 검사와 부적합 등록을 한다([2301 자료](https://static.sw.cdn.siemens.com/siemens-disw-assets/public/1kkWrI2rAlzfubdVTLAjvh/en-US/Siemens%20SW%20Whats%20New%20Opcenter%20Execution%20Discrete%202301%20Fact%20Sheet.pdf)).
- 부적합이 걸린 물건을 격리 표시해, 재작업이나 폐기를 정할 때까지 다음 공정으로 못 가게 한다([2507 소개](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2507/)).
- 작업지시 사이의 앞뒤 관계와 끝난 정도를 그림으로 본다([2501 소개](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2501/)).
- 옛 공정 계획으로 만든 작업지시를 찾아 새 계획으로 고친다([2407.0001 소개](https://blogs.sw.siemens.com/opcenter/whats-new-in-opcenter-execution-discrete-2407-0001-version-update/)).
- 확인하지 못함: Routing 판의 승인 상태와 승인자, 멈춤 사유 목록.

### Tulip

- 작업자가 작업지시를 고르고, 지침을 보며 일하고, 끝낸 수량을 적는다. 작업지시의 상태와 완료 수량이 함께 바뀐다([작업 실행 앱](https://support.tulip.co/docs/order-execution)).
- 작업지시에 폐기 수량이 있고, 작업장 기록에 구간마다 불량 수량이 남는다(같은 문서).
- 성과 단말은 작업지시를 고르게 하고 양품과 불량을 받는다([성과 단말](https://support.tulip.co/docs/performance-visibility-terminal-1)).
- 작업장 하나에 화면 하나를 둔다. 화면은 휴대 전화, 태블릿, 컴퓨터다([현장 관리](https://support.tulip.co/docs/shop-floor-management)).
- 화면(앱)의 판: 고치는 판은 하나이고, 승인을 기다리는 동안 못 고치며, 승인자가 모두 승인한 판만 현장에서 돈다. 거절에는 까닭이 필요하다([앱 승인](https://support.tulip.co/docs/app-approvals)). 상위 요금제의 기능이라고 적혀 있다.
- 확인하지 못함: Routing을 품목별 기준정보로 따로 두는지.

### Plex MES(Rockwell)

- 작업장 단말 하나에서 작업, 준비(셋업), 검사표를 함께 본다([MES 소개](https://plex.rockwellautomation.com/en-us/products/manufacturing-execution-system.html)).
- Routing은 부품을 만드는 단계의 차례이고, 작업 번호·이름, 승인된 작업장과 외주처, 필요 인원을 갖는다. 준비 시간과 준비가 늦어진 까닭도 적는다([자료 plex-wp008](https://literature.rockwellautomation.com/idc/groups/literature/documents/wp/plex-wp008_-en-p.pdf)와 [운영 관리 자료](https://plex.rockwellautomation.com/en-us/resources/10304-gaining-operational-control-w-p-updated.html). 검색이 두 자료를 묶어 보여 줘, 어느 문장이 어느 쪽인지는 가르지 못했다).
- 필요한 검사표를 채우지 않으면 생산을 기록하지 못하게 한다. 불량은 사유 코드를 골라 적는다([실수 방지 자료](https://plex.rockwellautomation.com/en-us/resources/10199-6-ways-error-proofing-protects-your-manufacturing-business.html)와 위 자료. 같은 한계).
- 생산을 기록하면 투입 재고를 자동으로 뺀다([자동차용 소개](https://plex.rockwellautomation.com/en-us/resources/plex-mes-automotive.html)와 MES 소개).
- 확인하지 못함: Routing 판의 승인 절차, 작업자 화면의 자세한 동작.

### Odoo Shop Floor

- 작업 카드에서 시작하면 시간이 돌고, 다시 누르면 멈추고, 완료를 누르면 목록에서 사라진다. 한 사람이 여러 작업을 함께 하면 시간을 작업마다 따로 잰다([19.0 시간 기록](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_tracking.html)).
- 공용 단말에서 직원을 고르고 PIN으로 확인한다(같은 문서). "내 작업" 보기가 있다([20.0 시간 기록](https://www.odoo.com/documentation/20.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_tracking.html)).
- 불량 난 자재를 폐기 위치로 보낸다([19.0 개요](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/shop_floor/shop_floor_overview.html)).
- 확인하지 못함: 작업장 막기와 그 사유, 수량을 나눠 등록하는 방법.

## 비교

"지금 FlowMat"은 FlowMat `dev`(`bc9e614`)의 코드와 `docs/domain`, `docs/status/CURRENT_CAPABILITIES.md`를 읽은 것이다.

| 영역 | 제품들 | 지금 FlowMat | 정함 |
|---|---|---|---|
| 공정 순서(Routing) | Opcenter·Plex: 품목의 작업 차례와 쓸 수 있는 작업장. Opcenter는 대체 경로 | 없다. 생산이 공정도(Workflow Revision)를 따른다 | **가져온다.** 품목별 Routing, 차례·작업장·표준 시간·투입 자재. 대체 경로는 안 한다: 작은 공장의 첫 쓰임에 없어도 되고, 직선이 반장이 고치기 쉽다 |
| 판과 승인 | Tulip: 고치는 판 하나, 승인 중 잠금, 거절 까닭 | BOM에 같은 모양이 있다(초안 → 승인 대기 → 승인 → 폐기, 기간이 겹치면 거절, 소유자 승인) | **가져온다.** BOM과 같은 규칙. 상태는 ADR-081대로 셋(초안·승인·폐기). 승인 대기는 승인자가 둘 이상 필요해지면 더한다 |
| 작업자 화면 | 넷 모두 있다. 시작·멈춤·완료와 수량 | 없다. 실행 상세(`pages/runs`)는 책상 앞의 화면이고 패널이 많다. 실행의 상태에 멈춤이 없다 | **가져온다.** 한 화면에 내 작업과 큰 단추만. 멈춤을 상태로 둔다 |
| 수량과 불량 | 양품·불량, 사유 코드 | 산출 기록과 불량 기록이 따로다. 불량 종류는 적을 수 있으나 작업자가 고르는 사유 목록이 아니다 | **가져온다.** 양품과 불량을 한 번에, 불량은 사유를 고른다. 여러 번 나눠 적을 수 있다 |
| 진행 현황 | 작업장·작업지시 현황 | 작업지시 목록, 설비 부하표, 계획 대 실제(끝난 실행만) | **가져온다.** 반장이 지금 무엇이 돌고 멈췄는지 한눈에. 앞뒤 관계 그림은 안 한다: 작업지시 수가 적다 |
| 작업 지침과 검사 | Plex: 검사표를 채워야 기록 | 있다. 지침의 판·단계 확인·값 한계, 검사 기준, 마감 막기 | **잇는다.** 새로 만들지 않고 옮겨 와 Routing 단계에 붙인다. 필수 검사 전에는 완료를 막는다 |
| 부적합 | Opcenter: 격리해 다음 공정을 막음 | 있다. NCR·시정 조치·효과 확인, LOT 격리 | **그대로 옮긴다.** 더 만들지 않는다. 작업자에게는 "문제 알림" 단추 하나면 된다 |
| 설비 비가동 | Plex: 작업장마다 생산·준비·정비·정지 기록 | 설비 달력과 정지 기간(정비·고장·기타)이 있다. 현장에서 시작·끝을 누르는 길은 없다 | **가져온다.** 단말에서 멈춤과 사유. 설비에 직접 연결하는 자동 수집은 안 한다: 실제 설비 연결은 범위 밖이다 |
| 준비(셋업) | Plex: 준비 시간과 늦어진 까닭 | 있다. 전환 시간 규칙과 실제 준비 기록 | **그대로 옮긴다** |
| 공용 단말의 사람 확인 | Odoo: 직원 고르기와 PIN | 없다. 사람마다 로그인한다. 작업자 근무표·출퇴근은 있다 | **가져온다, 나중에.** 로그인과 권한을 건드리므로 설계를 따로 한다 |
| 재고 차감 | Plex: 생산 기록과 함께 차감 | 실행 투입이 원장을 움직인다 | **여기서는 안 한다.** 원장은 ERP의 것이다. MES는 투입·산출을 실적으로 남기고, ERP가 연결되면 이동을 요청한다 |
| 단말 화면을 사용자가 조립 | Tulip의 중심 기능 | 없다 | **안 한다.** 작은 공장에는 화면을 만들 사람이 없다. 정해진 화면 하나가 바로 되는 편이 낫다 |
| SPC·OEE | Plex: 관리도와 설비 효율 | 검사 기록과 요약이 있다. OEE는 없다 | **미룬다.** 수량·불량·멈춤이 날마다 들어온 뒤에야 숫자에 뜻이 있다 |

## 만들 순서

앞의 것이 뒤의 것의 재료가 되게 놓았다.

| # | 만들 것 | 쓰는 사람 | 끝난 기준 |
|---|---|---|---|
| 1 | **Routing과 승인.** 품목 사본, 단계·작업장·표준 시간·투입 자재, 판과 유효 기간 | 반장 | 오늘 쓸 승인본을 품목으로 찾는다. 승인본은 바뀌지 않는다 |
| 2 | **오늘의 작업과 시작·멈춤·완료.** 승인본을 고정한 작업지시, 양품·불량 수량, 다시 눌러도 한 번만 기록 | 작업자 | 태블릿에서 글자 입력 없이 작업 하나를 끝낸다 |
| 3 | **반장의 진행 현황.** 도는 것·멈춘 것·늦은 것, 목표 대비 수량 | 반장 | 사무실에서 현장에 묻지 않고 안다 |
| 4 | **멈춤과 불량의 사유.** 공장마다 고치는 짧은 목록, 사유별 합계 | 작업자·반장 | 한 주의 가장 큰 사유 셋이 나온다 |
| 5 | **단계에 붙은 지침과 필수 검사.** 확인하지 않으면 완료할 수 없다 | 작업자 | 빠뜨린 검사가 없다 |
| 6 | **설비 비가동.** 작업과 상관없이 설비의 멈춤을 시작·끝으로 기록 | 작업자·반장 | 설비별 멈춘 시간이 나온다 |
| 7 | **공용 단말의 작업자 확인.** 이름을 고르고 짧은 번호로 확인 | 작업자 | 한 단말을 여럿이 써도 누가 했는지 남는다 |
| 8 | **투입·산출 LOT와 ERP 연결.** 실적을 이벤트로 내고 재고 이동은 ERP에 요청 | 반장 | 재고를 두 번 적지 않는다 |

5·6은 FlowMat에 이미 있는 품질·설비를 옮기는 일과 겹친다. 사본이 둘이 되지 않도록 옮기는 계획을 먼저 정한다.

## 하지 않을 것

- 재고 원장, 단가, 회계(ERP의 것)
- 화면 조립 도구, 설비 자동 연결, AI 일정
- Routing의 분기·대체 경로·병렬. 요구가 오면 새 결정으로 연다
