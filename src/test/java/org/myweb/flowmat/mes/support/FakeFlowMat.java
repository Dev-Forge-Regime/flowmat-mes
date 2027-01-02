package org.myweb.flowmat.mes.support;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.identity.flowmat.CallerToken;
import org.myweb.flowmat.mes.item.ItemSource;
import org.myweb.flowmat.mes.lot.LotSource;
import org.myweb.flowmat.mes.lot.LotStock;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.project.ProjectMembers;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * FlowMat in memory: the bearer token is the user's id, and refusals are FlowMat's (401, 404, 403). Asking it inside a transaction
 * fails: the real one is asked over the network, and a slow answer would hold a connection and perhaps a lock. What it answered
 * before in the same request it answers again anywhere, as the real one does.
 */
public class FakeFlowMat implements SignIn, ProjectAccess, ItemSource, ProjectCalendar, ProjectMembers, LotSource, LotStock {
    private final Map<String, Map<String, String>> members = new ConcurrentHashMap<>();
    private final Map<String, List<SourceItem>> items = new ConcurrentHashMap<>();
    private final Map<String, Set<LocalDate>> holidays = new ConcurrentHashMap<>();
    private final Map<String, ZoneId> zones = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Lot>> lots = new ConcurrentHashMap<>();
    private final Map<String, List<String>> stock = new ConcurrentHashMap<>();
    private final Map<String, String> lotStatus = new ConcurrentHashMap<>();
    /** Stock movements by request id, as FlowMat keeps them. */
    private final Map<String, String> movements = new ConcurrentHashMap<>();
    private volatile String trouble;
    private final ThreadLocal<Boolean> allowed = new ThreadLocal<>();

    public void member(String projectId, String userId, String role) {
        members.computeIfAbsent(projectId, id -> Collections.synchronizedMap(new LinkedHashMap<>())).put(userId, role);
    }

    public void lot(String projectId, String lotId, String itemId, String lotNo) {
        lots.computeIfAbsent(projectId, id -> new ConcurrentHashMap<>()).put(lotId, new Lot(lotId, itemId, lotNo, "available"));
    }

    @Override
    public Optional<Lot> findProjectLot(String projectId, String lotId) {
        ask("lot." + lotId);
        return Optional.ofNullable(lots.getOrDefault(projectId, Map.of()).get(lotId));
    }

    /** The LOT's stock records and its status. */
    public void stock(String lotId, String status, String... records) {
        stock.put(lotId, List.of(records));
        lotStatus.put(lotId, status);
    }

    /** The next movement: {@code lost} is carried out and its answer never arrives, {@code down} does not arrive. */
    public void nextMovement(String trouble) {
        this.trouble = trouble;
    }

    public Map<String, String> movements() {
        return movements;
    }

    @Override
    public String status(String lotId) {
        askAnew();
        return lotStatus.getOrDefault(lotId, "available");
    }

    @Override
    public List<String> records(String projectId, String itemId, String lotId) {
        askAnew();
        return stock.getOrDefault(lotId, List.of());
    }

    @Override
    public void quarantine(String inventoryId, String requestId, String inspectionId, String note) {
        askAnew();
        String now = trouble;
        trouble = null;
        if ("down".equals(now)) {
            throw new BusinessException(ErrorCode.BAD_GATEWAY);
        }
        String before = movements.get(requestId);
        if (before != null && !before.equals(inventoryId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "requestId was already used for a different stock movement.");
        }
        if (before == null) {
            String lotId = stock.entrySet().stream().filter(one -> one.getValue().contains(inventoryId)).map(Map.Entry::getKey).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
            if (!"available".equals(lotStatus.get(lotId))) {
                throw new BusinessException(ErrorCode.CONFLICT, "This stock is " + lotStatus.get(lotId) + ".");
            }
            lotStatus.put(lotId, "quarantined");
            movements.put(requestId, inventoryId);
        }
        if ("lost".equals(now)) {
            throw new BusinessException(ErrorCode.BAD_GATEWAY);
        }
    }

    private void askAnew() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("FlowMat was asked inside a transaction.");
        }
    }

    public void removeMember(String projectId, String userId) {
        members.get(projectId).remove(userId);
    }

    /** The project is gone, as after FlowMat deleted it. */
    public void forget(String projectId) {
        members.remove(projectId);
        zones.remove(projectId);
        holidays.remove(projectId);
    }

    public void zone(String projectId, String zoneId) {
        zones.put(projectId, ZoneId.of(zoneId));
    }

    public void items(String projectId, SourceItem... some) {
        items.put(projectId, List.of(some));
    }

    @Override
    public String requireUserId() {
        ask("user");
        return CallerToken.current().map(header -> header.substring(7).trim())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    @Override
    public void requireRead(String projectId) {
        require(projectId, Set.of("owner", "editor", "viewer"));
    }

    @Override
    public void requireWrite(String projectId) {
        require(projectId, Set.of("owner", "editor"));
    }

    @Override
    public void requireOwner(String projectId) {
        require(projectId, Set.of("owner"));
    }

    @Override
    public List<SourceItem> items(String projectId) {
        ask("items");
        return items.getOrDefault(projectId, List.of());
    }

    @Override
    public void prepare(String projectId) {
        requireRead(projectId);
    }

    @Override
    public void prepareDays(String projectId) {
        ask("calendar");
    }

    @Override
    public ZoneId zone(String projectId) {
        ask("calendar");
        return zones.getOrDefault(projectId, ZoneId.of("Asia/Seoul"));
    }

    @Override
    public Set<LocalDate> holidays(String projectId, LocalDate first, LocalDate last) {
        ask("calendar");
        return holidays.getOrDefault(projectId, Set.of()).stream().filter(day -> !day.isBefore(first) && !day.isAfter(last))
            .collect(Collectors.toSet());
    }

    public void holiday(String projectId, String day, boolean on) {
        Set<LocalDate> days = holidays.computeIfAbsent(projectId, id -> ConcurrentHashMap.newKeySet());
        if (on) {
            days.add(LocalDate.parse(day));
        } else {
            days.remove(LocalDate.parse(day));
        }
    }

    @Override
    public boolean canRead(String projectId, String userId) {
        return readers(projectId).contains(userId);
    }

    @Override
    public String ownerOf(String projectId) {
        ask("members");
        Map<String, String> roles = members.getOrDefault(projectId, Map.of());
        synchronized (roles) {
            return roles.entrySet().stream().filter(one -> "owner".equals(one.getValue())).map(Map.Entry::getKey).findFirst().orElse(null);
        }
    }

    @Override
    public List<String> readers(String projectId) {
        ask("members");
        Map<String, String> roles = members.getOrDefault(projectId, Map.of());
        synchronized (roles) {
            return roles.entrySet().stream().sorted((one, other) -> Boolean.compare("owner".equals(other.getValue()), "owner".equals(one.getValue())))
                .map(Map.Entry::getKey).toList();
        }
    }

    @Override
    public void prepareMembers(String projectId) {
        ask("members");
    }

    /** For a test that holds a transaction of its own open around a request, to make another one wait. */
    public <T> T insideATestsTransaction(Supplier<T> work) {
        allowed.set(true);
        try {
            return work.get();
        } finally {
            allowed.remove();
        }
    }

    private void ask(String what) {
        if (TransactionSynchronizationManager.isActualTransactionActive() && allowed.get() == null
            && CallerToken.remembered("fake." + what).isEmpty()) {
            throw new IllegalStateException("FlowMat was asked inside a transaction.");
        }
        CallerToken.remember("fake." + what, true);
    }

    private void require(String projectId, Set<String> allowed) {
        String user = requireUserId();
        Map<String, String> roles = members.get(projectId);
        if (roles == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (!allowed.contains(roles.getOrDefault(user, ""))) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
