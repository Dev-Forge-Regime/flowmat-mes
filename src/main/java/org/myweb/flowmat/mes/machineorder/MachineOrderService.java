package org.myweb.flowmat.mes.machineorder;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.equipment.domain.entity.Equipment;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.global.IdGenerator;
import org.myweb.flowmat.mes.global.Input;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.machineorder.MachineOrder.Step;
import org.myweb.flowmat.mes.machineorder.MachineOrderStore.Row;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The order of work on each machine, set by hand (docs/machine-order.md). It advises: any step can still be started. */
@Service
public class MachineOrderService {
    private static final int MAX_STEPS = 500;

    private final MachineOrderStore store;
    private final EquipmentRepository equipment;
    private final ProjectCalendar calendar;
    private final ProjectAccess access;
    private final SignIn signIn;
    private final IdGenerator ids;
    private final TransactionTemplate writing;

    public MachineOrderService(MachineOrderStore store, EquipmentRepository equipment, ProjectCalendar calendar, ProjectAccess access, SignIn signIn,
                               IdGenerator ids, PlatformTransactionManager transactions) {
        this.store = store;
        this.equipment = equipment;
        this.calendar = calendar;
        this.access = access;
        this.signIn = signIn;
        this.ids = ids;
        this.writing = new TransactionTemplate(transactions);
    }

    /** Each machine with something to do up to today. */
    public List<MachineOrder> list(String projectId) {
        access.requireRead(projectId);
        return orders(store.find(projectId, calendar.today(projectId)));
    }

    /**
     * A new order, made from the version the person saw. Steps that are over by now are left out of it, and those that came meanwhile stay
     * behind it. The order as it is already, sent again, changes nothing.
     */
    public MachineOrder save(String equipmentId, MachineOrder.Request request) {
        String actor = signIn.requireUserId();
        Equipment machine = equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N").orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        String projectId = machine.getProjectId();
        access.requireWrite(projectId);
        LocalDate today = calendar.today(projectId);
        List<String> wanted = request.jobStepIds() == null ? List.of() : request.jobStepIds();
        if (wanted.size() > MAX_STEPS) {
            throw Input.bad("한 설비에 " + MAX_STEPS + "개까지 순서를 정할 수 있습니다.");
        }
        if (wanted.contains(null) || new HashSet<>(wanted).size() != wanted.size()) {
            throw Input.bad("같은 작업이 두 번 있거나 비어 있습니다.");
        }
        return writing.execute(status -> {
            store.lock(equipmentId);
            if (!store.stepsOf(equipmentId, wanted).containsAll(wanted)) {
                throw Input.bad("이 설비의 작업이 아닌 것이 있습니다.");
            }
            List<Row> now = of(projectId, equipmentId, today);
            Set<String> open = now.stream().map(Row::jobStepId).collect(Collectors.toSet());
            List<String> next = wanted.stream().filter(open::contains).toList();
            if (!next.equals(now.stream().filter(one -> one.position() != null).map(Row::jobStepId).toList())) {
                int version = store.version(equipmentId);
                if (request.expectedVersion() == null || request.expectedVersion() != version) {
                    throw new BusinessException(ErrorCode.CONFLICT, "다른 사람이 먼저 순서를 바꿨습니다. 지금 순서를 보고 다시 정하세요.");
                }
                store.add(ids.generate(), projectId, equipmentId, version + 1, actor, OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS), next);
            }
            return orders(of(projectId, equipmentId, today)).stream().findFirst()
                .orElseGet(() -> new MachineOrder(equipmentId, machine.getEquipmentName(), store.version(equipmentId), null, null, List.of()));
        });
    }

    private List<Row> of(String projectId, String equipmentId, LocalDate today) {
        return store.find(projectId, today).stream().filter(one -> one.equipmentId().equals(equipmentId)).toList();
    }

    private static List<MachineOrder> orders(List<Row> rows) {
        return rows.stream().collect(Collectors.groupingBy(Row::equipmentId, LinkedHashMap::new, Collectors.toList())).values().stream().map(some -> {
            List<Step> steps = new ArrayList<>();
            boolean waits = false;
            for (Row one : some) {
                steps.add(new Step(one.jobStepId(), one.jobNo(), one.itemName(), one.stepName(), one.status(), one.workDate(), one.target(), one.unit(),
                    one.position() != null, waits && "running".equals(one.status())));
                waits |= one.position() != null && "ready".equals(one.status());
            }
            Row any = some.getFirst();
            return new MachineOrder(any.equipmentId(), any.equipmentName(), any.version() == null ? 0 : any.version(), any.changedBy(), any.changedAt(), steps);
        }).toList();
    }
}
