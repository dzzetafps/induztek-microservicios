package cl.duocuc.usuarios.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
class RecuperacionConfig {

    @Bean(defaultCandidate = false)
    ThreadPoolTaskExecutor tareasRecuperacion() {
        ThreadPoolTaskExecutor tareas = new ThreadPoolTaskExecutor();
        tareas.setCorePoolSize(2);
        tareas.setMaxPoolSize(2);
        tareas.setQueueCapacity(32);
        return tareas;
    }
}
