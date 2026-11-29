package ru.locus;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Unpoly — единственная сторонняя библиотека страниц (ADR-0066) — отдаётся
 * с самого Локуса по постоянному адресу {@link #SCRIPT}.
 *
 * Файл лежит в WebJar под каталогом с номером версии. Номер не пишется
 * в шаблон: выражение в {@code th:src} каркаса пришлось бы брать из модели,
 * а страницу отказа рисует и обработчик исключения, которому атрибуты модели
 * не достаются; обращения к классу и бину Thymeleaf в адресе запрещает.
 * Поэтому адрес постоянный, а каталог версии этот обработчик находит
 * при старте по {@code pom.properties} самого WebJar — версия поднимается
 * в {@code pom.xml} и только там. Нет WebJar — Локус не поднимается:
 * страницы молча остались бы без скрипта.
 */
@Configuration
public class UnpolyResources implements WebMvcConfigurer {

    /** Адрес скрипта Unpoly; его подключает {@code shell :: head}. */
    public static final String SCRIPT = "/vendor/unpoly/unpoly.min.js";

    private static final String POM = "/META-INF/maven/org.webjars.npm/unpoly/pom.properties";

    private final String location = "classpath:/META-INF/resources/webjars/unpoly/" + version() + "/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/vendor/unpoly/**").addResourceLocations(location);
    }

    private static String version() {
        try (InputStream in = UnpolyResources.class.getResourceAsStream(POM)) {
            if (in == null) {
                throw new IllegalStateException("Нет WebJar Unpoly: " + POM);
            }
            Properties pom = new Properties();
            pom.load(in);
            return pom.getProperty("version");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
