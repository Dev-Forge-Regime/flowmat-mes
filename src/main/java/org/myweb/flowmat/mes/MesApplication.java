package org.myweb.flowmat.mes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** The shop floor's service: routings, and later the work done on them. It has a database of its own. */
@SpringBootApplication
public class MesApplication {
    public static void main(String[] args) {
        SpringApplication.run(MesApplication.class, args);
    }
}
