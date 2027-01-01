package org.myweb.flowmat.mes.project;

import java.util.List;

/** Who is in a project, which FlowMat keeps. Answers and never refuses; callers check access. */
public interface ProjectMembers {

    /** Whether the user can read the project: they own it or are an active member. */
    boolean canRead(String projectId, String userId);

    /** The project's owner. */
    String ownerOf(String projectId);

    /** The owner first, then the active members in FlowMat's order. */
    List<String> readers(String projectId);

    /** Asks now for what the rest of the request may need, so it need not be asked in a transaction. */
    void prepareMembers(String projectId);
}
