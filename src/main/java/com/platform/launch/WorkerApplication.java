package com.platform.launch;

import com.platform.name.NameApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

public final class WorkerApplication {
    private WorkerApplication() {}

    public static void main(String[] args) {
        new SpringApplicationBuilder(NameApplication.class)
                .web(WebApplicationType.NONE)
                // Only the API may initialize the shared database, including in production.
                .initializers(context -> context.getEnvironment().getPropertySources().addFirst(
                        new MapPropertySource("worker", Map.of(
                                "spring.flyway.enabled", false,
                                "spring.jpa.hibernate.ddl-auto", "none",
                                "platform.integrations.erpnext.schema-compatibility-enabled", false))))
                .run(args);
    }
}
