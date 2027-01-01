package org.myweb.flowmat.mes.identity.flowmat;

import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.global.BusinessException;
import org.myweb.flowmat.mes.global.ErrorCode;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Sign-in and project access from FlowMat's API, by FlowMat's own rules: {@code GET /users/me} for who is signed in;
 * {@code GET /projects/{id}/edition} for reading, which FlowMat refuses to a non-member and whose MES flag says whether the
 * project uses MES (FlowMat ADR-059); {@code GET /project-members?projectId=} for the caller's role. Answers are kept for the
 * rest of the request.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "mes.identity.provider", havingValue = "flowmat", matchIfMissing = true)
public class FlowMatIdentity implements SignIn, ProjectAccess {
    private static final Set<String> WRITERS = Set.of("owner", "editor");
    private static final Set<String> OWNERS = Set.of("owner");

    private final FlowMatClient flowMat;

    @Override
    public String requireUserId() {
        if (CallerToken.remembered("mes.userId").orElse(null) instanceof String userId) {
            return userId;
        }
        String userId = flowMat.get("/users/me").path("userId").asString("");
        if (userId.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        CallerToken.remember("mes.userId", userId);
        return userId;
    }

    @Override
    public void requireRead(String projectId) {
        String key = "mes.read." + projectId;
        if (CallerToken.remembered(key).isPresent()) {
            return;
        }
        if (!flowMat.get("/projects/{projectId}/edition", projectId).path("mes").asBoolean(true)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "이 프로젝트는 MES를 쓰지 않습니다. 프로젝트 소유자가 설정에서 켤 수 있습니다.");
        }
        CallerToken.remember(key, Boolean.TRUE);
    }

    @Override
    public void requireWrite(String projectId) {
        requireRole(projectId, WRITERS, "이 프로젝트를 고칠 권한이 없습니다.");
    }

    @Override
    public void requireOwner(String projectId) {
        requireRole(projectId, OWNERS, "프로젝트 소유자만 할 수 있습니다.");
    }

    @Override
    public void prepare(String projectId) {
        requireRead(projectId);
        role(projectId);
    }

    private void requireRole(String projectId, Set<String> allowed, String refusal) {
        requireRead(projectId);
        if (!allowed.contains(role(projectId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, refusal);
        }
    }

    private String role(String projectId) {
        String key = "mes.role." + projectId;
        if (CallerToken.remembered(key).orElse(null) instanceof String role) {
            return role;
        }
        String userId = requireUserId();
        String role = "";
        for (JsonNode member : flowMat.get("/project-members?projectId={projectId}", projectId)) {
            if (userId.equals(member.path("userId").asString(""))) {
                role = member.path("projectRole").asString("").toLowerCase(Locale.ROOT);
                break;
            }
        }
        CallerToken.remember(key, role);
        return role;
    }
}
