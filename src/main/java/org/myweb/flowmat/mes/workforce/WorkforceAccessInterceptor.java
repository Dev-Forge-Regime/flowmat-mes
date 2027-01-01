package org.myweb.flowmat.mes.workforce;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.myweb.flowmat.mes.project.ProjectMembers;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Asks FlowMat about the caller, the members, the time zone and the holidays before a request about workers reaches its service, for
 * the reason {@code EquipmentAccessInterceptor} gives. The services still decide who may see and change what.
 */
@Configuration
@RequiredArgsConstructor
public class WorkforceAccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final SignIn signIn;
    private final ProjectAccess access;
    private final ProjectMembers members;
    private final ProjectCalendar calendar;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/projects/*/workers/**", "/api/projects/*/workers", "/api/projects/*/labor-premiums/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        signIn.requireUserId();
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> path
            && path.get("projectId") instanceof String projectId) {
            access.prepare(projectId);
            members.prepareMembers(projectId);
            calendar.prepareDays(projectId);
        }
        return true;
    }
}
