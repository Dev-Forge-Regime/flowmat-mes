package org.myweb.flowmat.mes.project;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.flowmat.CallerToken;
import org.myweb.flowmat.mes.identity.flowmat.FlowMatClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /project-members?projectId=} as the caller, asked once for a request, for who the members are and for the caller's own
 * role. Names and mail addresses in the answer are not kept.
 */
@Component
@RequiredArgsConstructor
public class FlowMatProjectMembers implements ProjectMembers {
    private static final String OWNER = "owner";

    private final FlowMatClient flowMat;

    private record Member(String userId, String role) {
    }

    private record Members(List<Member> all) {
    }

    /** The active member's role in lowercase; empty for anyone else. */
    public Optional<String> roleOf(String projectId, String userId) {
        return active(projectId).stream().filter(one -> one.userId().equals(userId)).map(Member::role).findFirst();
    }

    @Override
    public boolean canRead(String projectId, String userId) {
        return roleOf(projectId, userId).isPresent();
    }

    @Override
    public String ownerOf(String projectId) {
        return active(projectId).stream().filter(one -> OWNER.equals(one.role())).map(Member::userId).findFirst().orElse(null);
    }

    @Override
    public List<String> readers(String projectId) {
        List<Member> ordered = new ArrayList<>(active(projectId));
        ordered.sort((one, other) -> Boolean.compare(OWNER.equals(other.role()), OWNER.equals(one.role())));
        return ordered.stream().map(Member::userId).distinct().toList();
    }

    @Override
    public void prepareMembers(String projectId) {
        active(projectId);
    }

    private List<Member> active(String projectId) {
        String key = "mes.members." + projectId;
        if (CallerToken.remembered(key).orElse(null) instanceof Members known) {
            return known.all();
        }
        List<Member> found = new ArrayList<>();
        for (JsonNode one : flowMat.get("/project-members?projectId={projectId}", projectId)) {
            String userId = one.path("userId").asString("");
            if (!userId.isBlank() && "active".equalsIgnoreCase(one.path("memberStatus").asString("active"))) {
                found.add(new Member(userId, one.path("projectRole").asString("").toLowerCase(Locale.ROOT)));
            }
        }
        CallerToken.remember(key, new Members(List.copyOf(found)));
        return found;
    }
}
