package cl.duoc.forousuarios;

import cl.duoc.forousuarios.recovery.*;
import cl.duoc.forousuarios.exception.RecoveryException;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.time.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecoveryBoundaryTest {
    @Test void entregaDeshabilitadaNoSimulaExito(){
        var delivery=new FileRecoveryDelivery("","http://127.0.0.1:4200","");
        assertThatThrownBy(delivery::ensureReady).isInstanceOf(RecoveryException.class);
    }
    @Test void buzonRechazaConfiguracionPublicaOURLNoFija() throws Exception {
        Path directory=Files.createTempDirectory("foro-delivery-");
        assertThatThrownBy(()->new FileRecoveryDelivery(directory.toString(),"http://127.0.0.1:4200","0.0.0.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new FileRecoveryDelivery(directory.toString(),"https://example.test","127.0.0.1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new FileRecoveryDelivery(directory.toString(),"http://127.0.0.1:4200?origen=otro","127.0.0.1")).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void entregaLocalPrivadaUsaOrigenFijoYNombreAleatorio() throws Exception {
        Path directory=Files.createTempDirectory("foro-delivery-");
        var delivery=new FileRecoveryDelivery(directory.toString(),"http://127.0.0.1:4200","127.0.0.1");
        delivery.deliver("persona@example.test","A".repeat(43));
        try(var files=Files.list(directory)){
            var paths=files.toList();assertThat(paths).hasSize(1);
            assertThat(paths.get(0).getFileName().toString()).doesNotContain("persona");
            assertThat(Files.readString(paths.get(0))).contains("http://127.0.0.1:4200/restablecer#token=");
            var acl=Files.getFileAttributeView(paths.get(0),AclFileAttributeView.class);
            if(acl!=null){assertThat(acl.getAcl()).hasSize(1);assertThat(acl.getAcl().get(0).principal()).isEqualTo(Files.getOwner(paths.get(0)));}
            else assertThat(Files.getPosixFilePermissions(paths.get(0))).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        }
    }
    @Test void colaLlenaSeRechazaAntesDePrometerAdmision() throws Exception {
        var service=mock(RecoveryService.class);var delivery=mock(RecoveryDelivery.class);
        var started=new CountDownLatch(1);var release=new CountDownLatch(1);
        doAnswer(inv->{started.countDown();release.await(5,TimeUnit.SECONDS);return null;}).when(service).solicitar(anyString());
        var executor=executor(1);
        try{
            var requests=new RecoveryRequests(service,delivery,executor,Clock.systemUTC());
            requests.accept("persona@example.test","ip");assertThat(started.await(2,TimeUnit.SECONDS)).isTrue();
            requests.accept("persona@example.test","ip");
            assertThatThrownBy(()->requests.accept("persona@example.test","ip")).isInstanceOf(RecoveryException.class);
        }finally{release.countDown();executor.shutdown();}
    }
    @Test void mapaDeSolicitudesEstaAcotadoYNoEvitaLimiteConIpsNuevas(){
        var executor=executor(2048);
        try{
            var requests=new RecoveryRequests(mock(RecoveryService.class),mock(RecoveryDelivery.class),executor,Clock.systemUTC());
            for(int i=0;i<1024;i++)requests.accept("persona@example.test","ip-"+i);
            assertThatThrownBy(()->requests.accept("persona@example.test","ip-extra")).isInstanceOf(RecoveryException.class);
        }finally{executor.shutdown();}
    }
    @Test void entregaNoDisponibleNoEncolaTrabajo(){
        var service=mock(RecoveryService.class);var delivery=mock(RecoveryDelivery.class);
        doThrow(RecoveryException.unavailable()).when(delivery).ensureReady();
        var executor=executor(1);
        try{
            var requests=new RecoveryRequests(service,delivery,executor,Clock.systemUTC());
            assertThatThrownBy(()->requests.accept("persona@example.test","ip")).isInstanceOf(RecoveryException.class);
            verifyNoInteractions(service);
        }finally{executor.shutdown();}
    }
    private ThreadPoolTaskExecutor executor(int capacity){
        var executor=new ThreadPoolTaskExecutor();executor.setCorePoolSize(1);executor.setMaxPoolSize(1);executor.setQueueCapacity(capacity);executor.initialize();return executor;
    }
}
