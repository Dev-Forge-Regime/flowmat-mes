package org.myweb.flowmat.mes.global;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** New row ids. */
@Component
public class IdGenerator {

    public String generate() {
        return UUID.randomUUID().toString();
    }
}
