package ru.locus;

import org.springframework.boot.web.server.MimeMappings;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.stereotype.Component;

/**
 * Тип манифеста приложения (design.md tablet-shell, Р7). Встроенный список
 * типов Spring Boot расширения {@code .webmanifest} не знает, а свойства
 * для сопоставления у него нет: без этой настройки браузер получил бы
 * {@code application/octet-stream} и манифест не прочёл.
 */
@Component
class ManifestMimeType implements WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> {

    @Override
    public void customize(ConfigurableServletWebServerFactory factory) {
        MimeMappings mappings = new MimeMappings();
        mappings.add("webmanifest", "application/manifest+json");
        factory.addMimeMappings(mappings);
    }
}
