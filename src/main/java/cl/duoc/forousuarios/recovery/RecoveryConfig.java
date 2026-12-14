package cl.duoc.forousuarios.recovery;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class RecoveryConfig {
    @Bean public ThreadPoolTaskExecutor recoveryExecutor(){
        var executor=new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);executor.setMaxPoolSize(2);executor.setQueueCapacity(32);
        executor.setThreadNamePrefix("recovery-");executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);return executor;
    }
}
