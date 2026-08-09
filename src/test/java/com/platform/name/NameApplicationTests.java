package com.platform.name;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "platform.integrations.erpnext.order-sync-enabled=false",
        "platform.integrations.erpnext.schema-compatibility-enabled=false",
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.task.scheduling.enabled=false"
})
class NameApplicationTests {

    @Test
    void contextLoads() {
    }

}
