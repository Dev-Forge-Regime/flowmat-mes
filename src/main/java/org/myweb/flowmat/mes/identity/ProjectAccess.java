package org.myweb.flowmat.mes.identity;

/**
 * What the signed-in user may do in a project. Apart from {@link SignIn} because an OIDC token says who someone is, not what they
 * may do in a project (FlowMat ADR-079 decision 9). Each check refuses with 401 when no one is signed in, 404 for a missing
 * project and 403 for too low a role.
 */
public interface ProjectAccess {

    /** The project's owner or an active member of any role. */
    void requireRead(String projectId);

    /** The project's owner or an active editor. */
    void requireWrite(String projectId);

    /** The project's owner, who approves. */
    void requireOwner(String projectId);

    /** As {@link #requireRead}, and asks now for what any later check in this request needs, so none asks in a transaction. */
    void prepare(String projectId);
}
