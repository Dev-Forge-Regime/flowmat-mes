package org.myweb.flowmat.mes.workforce.application;

import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectMembers;
import org.springframework.stereotype.Component;

/**
 * Why someone is off or works other hours on a day is for them and the project's owner: people write illness there, and everyone in
 * the project can read the dates. FlowMat shows it to everyone (docs/workforce.md).
 */
@Component
@RequiredArgsConstructor
class DayReasons {
    private final SignIn signIn;
    private final ProjectMembers members;

    boolean shownToCaller(String projectId, String workerId) {
        String caller = signIn.requireUserId();
        return caller.equals(workerId) || caller.equals(members.ownerOf(projectId));
    }
}
