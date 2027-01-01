package org.myweb.flowmat.mes.support;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.identity.flowmat.CallerToken;
import org.myweb.flowmat.mes.item.ItemSource;

/** FlowMat in memory: the bearer token is the user's id, and refusals are FlowMat's (401, 404, 403). */
public class FakeFlowMat implements SignIn, ProjectAccess, ItemSource {
    private final Map<String, Map<String, String>> members = new ConcurrentHashMap<>();
    private final Map<String, List<SourceItem>> items = new ConcurrentHashMap<>();

    public void member(String projectId, String userId, String role) {
        members.computeIfAbsent(projectId, id -> new ConcurrentHashMap<>()).put(userId, role);
    }

    public void items(String projectId, SourceItem... some) {
        items.put(projectId, List.of(some));
    }

    @Override
    public String requireUserId() {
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
        return items.getOrDefault(projectId, List.of());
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
