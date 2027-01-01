package org.myweb.flowmat.mes.identity;

/**
 * Who is signed in. This service has no accounts of its own. Today FlowMat answers ({@code identity.flowmat}); an OIDC provider
 * can answer later by adding an implementation and setting {@code mes.identity.provider} (docs/adr/ADR-001).
 */
public interface SignIn {

    /** The signed-in user's id. Refuses with 401 when no one is signed in. */
    String requireUserId();
}
