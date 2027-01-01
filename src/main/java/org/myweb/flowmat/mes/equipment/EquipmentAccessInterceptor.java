package org.myweb.flowmat.mes.equipment;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.myweb.flowmat.mes.equipment.repository.EquipmentRepository;
import org.myweb.flowmat.mes.identity.ProjectAccess;
import org.myweb.flowmat.mes.identity.SignIn;
import org.myweb.flowmat.mes.project.ProjectCalendar;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Asks FlowMat about the caller, the time zone and the holidays before an equipment request reaches its service. The services came
 * from FlowMat with their access checks inside their transactions; the answers asked for here are remembered for the request, so
 * those checks wait for no network while they hold a connection or a lock. The services still decide what is allowed.
 */
@Configuration
@RequiredArgsConstructor
public class EquipmentAccessInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final EquipmentRepository equipment;
    private final SignIn signIn;
    private final ProjectAccess access;
    private final ProjectCalendar calendar;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/equipments/*/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // First, so that someone not signed in cannot tell an id that exists from one that does not.
        signIn.requireUserId();
        // An unknown or deleted one is left to the service, which answers 404.
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> path
            && path.get("equipmentId") instanceof String equipmentId) {
            equipment.findByEquipmentIdAndDeletedYn(equipmentId, "N").ifPresent(one -> {
                access.prepare(one.getProjectId());
                calendar.prepareDays(one.getProjectId());
            });
        }
        return true;
    }
}
