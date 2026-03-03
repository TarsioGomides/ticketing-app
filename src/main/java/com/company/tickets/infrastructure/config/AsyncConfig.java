package com.company.tickets.infrastructure.config;

import com.company.tickets.infrastructure.security.TenantContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "asyncExecutor")
    public ThreadPoolTaskExecutor asyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("tickets-async-");
        executor.setTaskDecorator(tenantPropagatingDecorator());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    private TaskDecorator tenantPropagatingDecorator() {
        return task -> {

            Long tenantId = TenantContext.getCurrentTenant();
            Long userId   = TenantContext.getCurrentUser();

            return () -> {
                try {

                    TenantContext.setCurrentTenant(tenantId);
                    TenantContext.setCurrentUser(userId);
                    task.run();
                } finally {
                    TenantContext.clear();
                }
            };
        };
    }
}
