package cl.duoc.forousuarios.recovery;

import cl.duoc.forousuarios.exception.RecoveryException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.core.task.TaskRejectedException;
import org.slf4j.*;
import java.time.Clock;
import java.util.*;

@Service
public class RecoveryRequests {
    private static final Logger LOG=LoggerFactory.getLogger(RecoveryRequests.class);
    private final RecoveryService recovery;
    private final RecoveryDelivery delivery;
    private final ThreadPoolTaskExecutor executor;
    private final Clock clock;
    private record Window(long start,int count){}
    private final Map<String,Window> windows=new HashMap<>();
    public RecoveryRequests(RecoveryService recovery,RecoveryDelivery delivery,
            @Qualifier("recoveryExecutor") ThreadPoolTaskExecutor executor,Clock clock){
        this.recovery=recovery;this.delivery=delivery;this.executor=executor;this.clock=clock;
    }
    public void accept(String correo,String address){
        delivery.ensureReady();limit(address);
        try{executor.execute(()->{
            try{recovery.solicitar(correo);}catch(RuntimeException ex){LOG.warn("No se pudo completar una solicitud de recuperación ({})",ex.getClass().getSimpleName());}
        });}catch(TaskRejectedException ex){throw RecoveryException.unavailable();}
    }
    private synchronized void limit(String address){
        long now=clock.millis();windows.entrySet().removeIf(e->now-e.getValue().start()>=60000);
        Window window=windows.get(address);
        if(window==null){if(windows.size()>=1024)throw RecoveryException.unavailable();windows.put(address,new Window(now,1));}
        else{if(window.count()>=10)throw new RecoveryException(HttpStatus.TOO_MANY_REQUESTS,"Demasiadas solicitudes. Espera un minuto antes de reintentar.");
            windows.put(address,new Window(window.start(),window.count()+1));}
    }
}
