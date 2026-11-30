package bo.nexacreon.gateway.web;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Sirve el panel (nexacreon-web compilado, empaquetado en classpath:/static) desde el mismo
 * puerto que la API. Las rutas del panel (/cobros, /comercios...) no son archivos: se responde
 * index.html y el router de Vue decide. Las rutas de la API nunca caen en index.html.
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

    private static final String[] NOT_SPA = {"api/", "sim/", "webhooks/", "error"};

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Archivos con hash en el nombre: se pueden guardar en cache sin miedo.
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/static/assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic());

        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String path, Resource location) throws IOException {
                        Resource file = location.createRelative(path);
                        if (!path.isEmpty() && file.exists() && file.isReadable()) {
                            return file;
                        }
                        for (String prefix : NOT_SPA) {
                            if (path.startsWith(prefix)) {
                                return null;
                            }
                        }
                        Resource index = location.createRelative("index.html");
                        return index.exists() ? index : null;
                    }
                });
    }
}
