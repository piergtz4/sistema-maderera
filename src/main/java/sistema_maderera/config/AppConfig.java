package sistema_maderera.config;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

@Configuration
public class AppConfig {
    @Bean
    public Clock clock() { return Clock.system(ZoneId.of("America/Lima")); }

    @Bean(defaultCandidate = false)
    public RestClient clienteResend() {
        var conexiones = new SimpleClientHttpRequestFactory();
        conexiones.setConnectTimeout(Duration.ofSeconds(5));
        conexiones.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder()
                .baseUrl("https://api.resend.com")
                .requestFactory(conexiones)
                .build();
    }

    @Bean(defaultCandidate = false)
    public ThreadPoolTaskExecutor enviosRecuperacion() {
        ThreadPoolTaskExecutor envios = new ThreadPoolTaskExecutor();
        envios.setCorePoolSize(2);
        envios.setMaxPoolSize(2);
        envios.setQueueCapacity(32);
        envios.setThreadNamePrefix("recuperacion-clave-");
        return envios;
    }
}
