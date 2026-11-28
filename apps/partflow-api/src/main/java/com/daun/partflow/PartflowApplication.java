package com.daun.partflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PartflowApplication {

    public static void main(String[] args) {
        SpringApplication.run(PartflowApplication.class, args);
    }
}
