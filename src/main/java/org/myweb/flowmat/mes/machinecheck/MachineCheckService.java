package org.myweb.flowmat.mes.machinecheck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.equipment.application.EquipmentScheduleService;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.domain.entity.EquipmentStatusHistory;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.equipment.repository.EquipmentStatusHistoryRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.machinecheck.MachineCheckStore.Place;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Answer;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.AnswerRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.CheckList;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.CorrectionRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Day;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Fix;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Item;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.ItemRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Machine;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Month;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Sheet;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.SheetRequest;
import org.myweb.flowmat.mes.machinecheck.MachineCheckViews.Today;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The daily check of each machine before work (docs/machine-check.md). Access is asked before the transaction, as in jobs. */
@Service
public class MachineCheckService {
    private static final int MAX_ITEMS = 20;
    private static final int LOOK_BACK = 7;

    private final MachineCheckStore store;
    private final EquipmentRepository equipment;
    private final EquipmentStatusHistoryRepository statuses;
    private final EquipmentScheduleService schedules;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate writing;

    public MachineCheckService(MachineCheckStore store, EquipmentRepository equipment, EquipmentStatusHistoryRepository statuses,
                               EquipmentScheduleService schedules, ProjectCalendar calendar, ProjectAccess access, SignIn signIn, IdGenerator ids,
                               PlatformTransactionManager transactions) {
        this.store = store;
        this.equipment = equipment;
        this.statuses = statuses;
        this.schedules = schedules;
        this.calendar = calendar;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.writing = new TransactionTemplate(transactions);
    }

    /** Today's check of every machine in use, and everything found wrong that nobody has dealt with. */
    public Today today(String projectId) {
        access.requireRead(projectId);
        calendar.prepareDays(projectId);
        LocalDate today = calendar.today(projectId);
        LocalDate first = today.minusDays(LOOK_BACK);
        List<Equipment> all = equipment.findAllByProjectIdAndDeletedYnOrderByCreatedAtDesc(projectId, "N").stream()
            .filter(one -> !"inactive".equals(one.getEquipmentStatus()))
            .sorted(Comparator.comparing(Equipment::getEquipmentName).thenComparing(Equipment::getEquipmentId)).toList();
        Days days = new Days(projectId, all, first, today, today);
        List<Machine> machines = all.stream().map(one -> {
            Day now = days.of(one, today);
            List<CheckList> lists = days.lists(one);
            return new Machine(one.getEquipmentId(), one.getEquipmentName(), now.state(), inForce(lists, today), lists.isEmpty() ? null : lists.getLast(),
                now.sheet(), first.datesUntil(today).filter(day -> "missed".equals(days.of(one, day).state())).toList());
        }).toList();
        return new Today(today, machines, store.wrong(projectId));
    }

    /** One machine's month, for the sheet that is printed. */
    public Month month(String equipmentId, String month) {
        signIn.requireUserId();
        Equipment machine = machine(equipmentId);
        access.requireRead(machine.getProjectId());
        calendar.prepareDays(machine.getProjectId());
        LocalDate today = calendar.today(machine.getProjectId());
        YearMonth which;
        try {
            which = month == null ? YearMonth.from(today) : YearMonth.parse(month);
        } catch (java.time.format.DateTimeParseException e) {
            throw Input.bad("달은 2027-01처럼 적으세요.");
        }
        if (which.getYear() < 2000 || which.getYear() > 2999) {
            throw Input.bad("달을 확인하세요.");
        }
        Days days = new Days(machine.getProjectId(), List.of(machine), which.atDay(1), which.atEndOfMonth(), today);
        List<Day> each = which.atDay(1).datesUntil(which.atEndOfMonth().plusDays(1)).map(day -> days.of(machine, day)).toList();
        Set<String> used = new HashSet<>();
        each.forEach(one -> {
            CheckList list = one.sheet() != null ? null : inForce(days.lists(machine), one.day());
            used.add(one.sheet() != null ? one.sheet().listId() : list == null || "future".equals(one.state()) ? "" : list.listId());
        });
        return new Month(equipmentId, machine.getEquipmentName(), which.toString(),
            days.lists(machine).stream().filter(one -> used.contains(one.listId()) && !one.items().isEmpty()).toList(), each);
    }

    /** What is known of some machines over some days, read at once. */
    private final class Days {
        private final ZoneId zone;
        private final LocalDate today;
        private final Map<String, List<CheckList>> lists;
        private final Map<String, Map<LocalDate, Sheet>> sheets;
        private final Map<String, List<EquipmentStatusHistory>> changes;
        private final EquipmentScheduleService.Plans plans;

        private Days(String projectId, List<Equipment> some, LocalDate first, LocalDate last, LocalDate today) {
            List<String> equipmentIds = some.stream().map(Equipment::getEquipmentId).toList();
            this.zone = calendar.zone(projectId);
            this.today = today;
            this.lists = store.lists(equipmentIds);
            this.sheets = store.sheets(equipmentIds, first, last).stream()
                .collect(Collectors.groupingBy(Sheet::equipmentId, Collectors.toMap(Sheet::day, Function.identity())));
            this.changes = statuses.findAllByEquipmentIdInOrderByChangedAt(equipmentIds).stream()
                .collect(Collectors.groupingBy(EquipmentStatusHistory::getEquipmentId));
            this.plans = schedules.plans(projectId, equipmentIds, start(first), start(last.plusDays(1)));
        }

        private List<CheckList> lists(Equipment one) {
            return lists.getOrDefault(one.getEquipmentId(), List.of());
        }

        private Day of(Equipment one, LocalDate day) {
            Sheet sheet = sheets.getOrDefault(one.getEquipmentId(), Map.of()).get(day);
            if (sheet != null) {
                return new Day(day, "done", sheet);
            }
            if (day.isAfter(today)) {
                return new Day(day, "future", null);
            }
            CheckList list = inForce(lists(one), day);
            if (list == null || list.items().isEmpty()) {
                return new Day(day, "none", null);
            }
            if (!works(one, day)) {
                return new Day(day, "off", null);
            }
            return new Day(day, day.equals(today) ? "waiting" : "missed", null);
        }

        /** In use, a shift begins on the day, and planned downtime leaves some of the day. Without shifts nobody can say it is a day off. */
        private boolean works(Equipment one, LocalDate day) {
            return "active".equals(statusAtTheEndOf(one, day)) && plans.beginsOn(one, day).orElse(true)
                && plans.window(one, start(day), start(day.plusDays(1))).availableHours().signum() > 0;
        }

        private String statusAtTheEndOf(Equipment one, LocalDate day) {
            OffsetDateTime end = start(day.plusDays(1));
            // Undone by the first change after the day.
            return changes.getOrDefault(one.getEquipmentId(), List.of()).stream().filter(change -> !change.getChangedAt().isBefore(end)
                    && change.getPreviousStatus() != null).findFirst()
                .map(EquipmentStatusHistory::getPreviousStatus).orElse(one.getEquipmentStatus());
        }

        private OffsetDateTime start(LocalDate day) {
            return day.atStartOfDay(zone).toOffsetDateTime();
        }
    }

    private static CheckList inForce(List<CheckList> lists, LocalDate day) {
        return lists.stream().filter(one -> !one.effectiveFrom().isAfter(day)).reduce((earlier, later) -> later).orElse(null);
    }

    /** A new version of the machine's list: from today on, or from tomorrow when today's check was done. The same list again changes nothing. */
    public CheckList saveList(String equipmentId, MachineCheckViews.ListRequest request) {
        String actor = signIn.requireUserId();
        Equipment machine = machine(equipmentId);
        access.requireWrite(machine.getProjectId());
        LocalDate today = calendar.today(machine.getProjectId());
        List<Item> items = items(request.items() == null ? List.of() : request.items());
        return writing.execute(status -> {
            store.lock(equipmentId);
            List<CheckList> lists = store.lists(List.of(equipmentId)).getOrDefault(equipmentId, List.of());
            CheckList latest = lists.isEmpty() ? null : lists.getLast();
            if (latest != null && same(latest.items(), items)) {
                return latest;
            }
            int version = latest == null ? 0 : latest.versionNo();
            if (request.expectedVersion() == null || request.expectedVersion() != version) {
                throw new BusinessException(ErrorCode.CONFLICT, "다른 사람이 먼저 목록을 고쳤습니다. 다시 읽고 고치세요.");
            }
            LocalDate from = store.sheets(List.of(equipmentId), today, today).isEmpty() ? today : today.plusDays(1);
            if (latest != null && latest.effectiveFrom().isAfter(from)) {
                from = latest.effectiveFrom();
            }
            CheckList next = new CheckList(ids.generate(), version + 1, from, actor, items);
            store.add(machine.getProjectId(), equipmentId, next, now());
            return next;
        });
    }

    private List<Item> items(List<ItemRequest> requested) {
        if (requested.size() > MAX_ITEMS) {
            throw Input.bad("점검할 것은 " + MAX_ITEMS + "개까지입니다.");
        }
        Set<String> seen = new HashSet<>();
        List<Item> items = new ArrayList<>();
        for (ItemRequest one : requested) {
            String at = (items.size() + 1) + "번째 점검";
            if (one == null) {
                throw Input.bad(at + "이 비어 있습니다.");
            }
            String question = Input.required(one.question(), at, 200);
            if (!seen.add(question)) {
                throw Input.bad(question + "이(가) 두 번 있습니다.");
            }
            boolean measured = Boolean.TRUE.equals(one.measured());
            String unit = Input.optional(one.unit(), at + "의 단위", 20);
            BigDecimal lower = Input.number(one.lowerLimit(), at + "의 아래 한계");
            BigDecimal upper = Input.number(one.upperLimit(), at + "의 위 한계");
            if (!measured && (unit != null || lower != null || upper != null)) {
                throw Input.bad(at + "은 값을 재지 않아 단위와 한계를 둘 수 없습니다.");
            }
            if (measured && lower == null && upper == null) {
                throw Input.bad(at + "은 값을 재므로 한계를 하나 이상 적으세요.");
            }
            if (lower != null && upper != null && lower.compareTo(upper) > 0) {
                throw Input.bad(at + "의 아래 한계가 위 한계보다 큽니다.");
            }
            items.add(new Item(ids.generate(), items.size() + 1, question, measured, unit, lower, upper));
        }
        return items;
    }

    private static boolean same(List<Item> some, List<Item> others) {
        Function<Item, List<Object>> content = one -> java.util.Arrays.asList(one.question(), one.measured(), one.unit(), one.lowerLimit(), one.upperLimit());
        return some.stream().map(content).toList().equals(others.stream().map(content).toList());
    }

    /** Today's check, all of it at once. It is never written down for another day. Sent again with the same id it counts once. */
    public Sheet check(String equipmentId, SheetRequest request) {
        String actor = signIn.requireUserId();
        Equipment machine = machine(equipmentId);
        String projectId = machine.getProjectId();
        access.requireWrite(projectId);
        LocalDate today = calendar.today(projectId);
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String listId = Input.required(request.listId(), "점검 목록", 50);
        if (request.day() == null) {
            throw Input.bad("점검한 날이 필요합니다.");
        }
        List<AnswerRequest> given = request.answers() == null ? List.of() : request.answers();
        return writing.execute(status -> {
            store.lock(equipmentId);
            CheckList list = store.lists(List.of(equipmentId)).getOrDefault(equipmentId, List.of()).stream().filter(one -> one.listId().equals(listId))
                .findFirst().orElseThrow(() -> Input.bad("이 설비의 점검 목록이 아닙니다."));
            OffsetDateTime now = now();
            List<Answer> answers = answers(list, given, actor, now);
            Sheet earlier = store.sheetOfRequest(projectId, requestId).orElse(null);
            if (earlier != null) {
                if (!earlier.equipmentId().equals(equipmentId) || !earlier.day().equals(request.day()) || !earlier.checkedBy().equals(actor)
                    || !said(earlier.answers().stream().filter(one -> one.replacesId() == null).toList()).equals(said(answers))) {
                    throw new BusinessException(ErrorCode.CONFLICT, "같은 요청 번호로 다른 점검을 이미 적었습니다.");
                }
                return earlier;
            }
            if (!request.day().equals(today)) {
                throw new BusinessException(ErrorCode.CONFLICT, "점검은 그날에만 적습니다. 지난 날의 점검은 나중에 채울 수 없습니다.");
            }
            if ("inactive".equals(machine.getEquipmentStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "쓰지 않는 설비입니다.");
            }
            Sheet done = store.sheets(List.of(equipmentId), today, today).stream().findFirst().orElse(null);
            if (done != null) {
                throw new BusinessException(ErrorCode.CONFLICT, "오늘 점검은 " + done.checkedBy() + "이(가) 이미 적었습니다. 틀린 답은 고치기로 고치세요.");
            }
            if (!listId.equals(inForce(store.lists(List.of(equipmentId)).get(equipmentId), today).listId())) {
                throw new BusinessException(ErrorCode.CONFLICT, "점검 목록이 바뀌었습니다. 다시 읽고 적으세요.");
            }
            Sheet sheet = new Sheet(ids.generate(), equipmentId, today, listId, actor, now, answers);
            store.add(projectId, sheet, requestId);
            return sheet;
        });
    }

    private static Map<String, List<Object>> said(List<Answer> some) {
        Map<String, List<Object>> all = new HashMap<>();
        some.forEach(one -> all.put(one.itemId(), java.util.Arrays.asList(one.value(), one.passed(), one.note())));
        return all;
    }

    /** One answer to each question of the list. */
    private List<Answer> answers(CheckList list, List<AnswerRequest> given, String actor, OffsetDateTime now) {
        Map<String, AnswerRequest> byItem = new HashMap<>();
        for (AnswerRequest one : given) {
            if (one == null || one.itemId() == null || byItem.put(one.itemId(), one) != null) {
                throw Input.bad("점검마다 답이 하나여야 합니다.");
            }
        }
        if (list.items().isEmpty()) {
            throw Input.bad("점검할 것이 없는 목록입니다.");
        }
        List<Answer> answers = new ArrayList<>();
        for (Item item : list.items()) {
            AnswerRequest one = byItem.remove(item.itemId());
            if (one == null) {
                throw Input.bad("아직 답하지 않은 점검이 있습니다: " + item.question());
            }
            answers.add(answer(item, one.value(), one.passed(), one.note(), actor, now, null, null));
        }
        if (!byItem.isEmpty()) {
            throw Input.bad("목록에 없는 점검의 답이 있습니다.");
        }
        return answers;
    }

    private Answer answer(Item item, BigDecimal value, Boolean passed, String note, String actor, OffsetDateTime now, String replacesId, String reason) {
        BigDecimal number = Input.number(value, item.question() + "의 값");
        if (item.measured() != (number != null)) {
            throw Input.bad(item.question() + (item.measured() ? "의 값을 숫자로 적으세요." : "은(는) 값을 적지 않는 점검입니다."));
        }
        if (item.measured() == (passed != null)) {
            throw Input.bad(item.question() + (item.measured() ? "은(는) 한계로 판정합니다." : "이(가) 괜찮은지 고르세요."));
        }
        return new Answer(ids.generate(), item.itemId(), number, item.measured() ? item.holds(number) : passed, Input.optional(note, "메모", 500),
            actor, now, replacesId, reason, false, null);
    }

    /** Another answer in the place of a wrong one, which stays on record with the reason. */
    public Sheet correct(String answerId, CorrectionRequest request) {
        String actor = signIn.requireUserId();
        Place place = place(answerId);
        String requestId = Input.required(request.requestId(), "요청 번호", 100);
        String reason = Input.required(request.reason(), "고치는 까닭", 500);
        return writing.execute(status -> {
            store.lock(place.equipmentId());
            Sheet sheet = store.sheet(place.sheetId()).orElseThrow(MachineCheckService::notFound);
            Answer wrong = sheet.answers().stream().filter(one -> one.answerId().equals(answerId)).findFirst().orElseThrow();
            Item item = store.lists(List.of(place.equipmentId())).get(place.equipmentId()).stream().flatMap(one -> one.items().stream())
                .filter(one -> one.itemId().equals(wrong.itemId())).findFirst().orElseThrow();
            Answer next = answer(item, request.value(), request.passed(), request.note(), actor, now(), answerId, reason);
            Answer earlier = sheet.answers().stream().filter(one -> answerId.equals(one.replacesId())).findFirst().orElse(null);
            if (earlier != null) {
                if (store.broughtBy(earlier.answerId(), requestId) && earlier.answeredBy().equals(actor) && earlier.replaceReason().equals(reason)
                    && said(List.of(earlier)).equals(said(List.of(next)))) {
                    return sheet;
                }
                throw new BusinessException(ErrorCode.CONFLICT, "이미 고친 답입니다. 다시 읽어 확인하세요.");
            }
            if (said(List.of(wrong)).equals(said(List.of(next)))) {
                throw Input.bad("고친 것이 없습니다.");
            }
            store.add(sheet.sheetId(), next, requestId);
            return store.sheet(sheet.sheetId()).orElseThrow();
        });
    }

    /** What was done about something wrong, which takes it off the board. */
    public Sheet fix(String answerId, String done) {
        String actor = signIn.requireUserId();
        Place place = place(answerId);
        String text = Input.required(done, "한 일", 500);
        return writing.execute(status -> {
            store.lock(place.equipmentId());
            Sheet sheet = store.sheet(place.sheetId()).orElseThrow(MachineCheckService::notFound);
            Answer wrong = sheet.answers().stream().filter(one -> one.answerId().equals(answerId)).findFirst().orElseThrow();
            if (wrong.fix() != null) {
                if (wrong.fix().done().equals(text) && wrong.fix().doneBy().equals(actor)) {
                    return sheet;
                }
                throw new BusinessException(ErrorCode.CONFLICT, wrong.fix().doneBy() + "이(가) 먼저 적었습니다: " + wrong.fix().done());
            }
            if (wrong.passed() || wrong.replaced()) {
                throw new BusinessException(ErrorCode.CONFLICT, "이상이 없거나 이미 고친 답입니다. 다시 읽어 확인하세요.");
            }
            store.add(answerId, new Fix(text, actor, now()));
            return store.sheet(sheet.sheetId()).orElseThrow();
        });
    }

    private Equipment machine(String equipmentId) {
        return equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N").orElseThrow(MachineCheckService::notFound);
    }

    private Place place(String answerId) {
        Place place = store.placeOf(answerId).orElseThrow(MachineCheckService::notFound);
        access.requireWrite(place.projectId());
        return place;
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
