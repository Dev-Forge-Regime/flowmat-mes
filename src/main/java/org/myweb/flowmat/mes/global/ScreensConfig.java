package org.myweb.flowmat.mes.global;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Serves the built screens under /mes/ from the folder {@code mes.screens} names, as the image does (Dockerfile). Without one this
 * service answers its API only, and something else serves the screens. Their addresses are behind a #, so no path stands for a screen.
 */
@Configuration
@ConditionalOnExpression("!'${mes.screens:}'.isBlank()")
public class ScreensConfig implements WebMvcConfigurer {
    private final String folder;

    public ScreensConfig(@Value("${mes.screens}") String folder) {
        this.folder = "file:" + (folder.endsWith("/") ? folder : folder + "/");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/mes", "/mes/");
        registry.addViewController("/mes/").setViewName("forward:/mes/index.html");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Built files have their content in their names and never change; the page itself is asked for again after an upgrade.
        registry.addResourceHandler("/mes/assets/**").addResourceLocations(folder + "assets/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).immutable());
        registry.addResourceHandler("/mes/**").addResourceLocations(folder).setCacheControl(CacheControl.noCache());
    }
}
