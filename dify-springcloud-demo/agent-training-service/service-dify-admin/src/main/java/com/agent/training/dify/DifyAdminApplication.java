package com.agent.training.dify;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication(exclude = {
    DataSourceAutoConfiguration.class,
    DataSourceTransactionManagerAutoConfiguration.class,
    JdbcTemplateAutoConfiguration.class
})
@ComponentScan(basePackages = {"com.agent.training.dify", "com.agent.training.common", "com.dify.infra"})
@EnableFeignClients(basePackages = {"com.agent.training.task.client", "com.dify.infra.console.api"})
public class DifyAdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(DifyAdminApplication.class, args);
    }
}
