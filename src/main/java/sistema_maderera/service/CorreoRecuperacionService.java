package sistema_maderera.service;

import java.net.URI;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class CorreoRecuperacionService {
    private static final Logger log = LoggerFactory.getLogger(CorreoRecuperacionService.class);
    private final RecuperacionClaveService recuperaciones;
    private final RestClient clienteResend;
    private final TaskExecutor envios;
    private final URI urlBase;
    private final String remitente;
    private final String claveResend;

    public CorreoRecuperacionService(RecuperacionClaveService recuperaciones,
            @Qualifier("clienteResend") RestClient clienteResend,
            @Qualifier("enviosRecuperacion") TaskExecutor envios,
            @Value("${maderpro.recuperacion.url-base}") URI urlBase,
            @Value("${maderpro.recuperacion.remitente}") String remitente,
            @Value("${maderpro.recuperacion.clave-resend}") String claveResend) {
        this.recuperaciones = recuperaciones;
        this.clienteResend = clienteResend;
        this.envios = envios;
        this.urlBase = validarUrl(urlBase);
        this.remitente = remitente.strip();
        this.claveResend = claveResend.strip();
    }

    public boolean disponible() {
        return !remitente.isEmpty() && !claveResend.isEmpty();
    }

    // Solicita el envío fuera de la petición para que la respuesta sea siempre la misma
    public void solicitar(String usuario, String email) {
        if (!disponible()) {
            return;
        }
        try {
            envios.execute(() -> enviar(usuario, email));
        } catch (TaskRejectedException e) {
            log.warn("Cola de recuperación de contraseña ocupada.");
        }
    }

    private void enviar(String usuario, String email) {
        try {
            recuperaciones.prepararEnvio(usuario, email).ifPresent(datos -> {
                URI enlace = urlBase.resolve("/restablecer-clave?token=" + datos.token());
                Mensaje mensaje = new Mensaje(remitente, List.of(datos.destinatario()),
                        "MADERPRO | Recupera tu contraseña",
                        "Usa este enlace para crear una nueva contraseña de MADERPRO:\n\n"
                        + enlace + "\n\nEl enlace vence en " + datos.vigenciaMinutos() + " minutos y se usa una sola vez."
                        + "\nSi no solicitaste este cambio, puedes ignorar este correo.");
                clienteResend.post().uri("/emails")
                        .headers(headers -> headers.setBearerAuth(claveResend))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(mensaje)
                        .retrieve()
                        .toBodilessEntity();
            });
        } catch (RestClientResponseException e) {
            log.warn("Resend rechazó el correo de recuperación con HTTP {}.", e.getStatusCode().value());
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el correo de recuperación ({}).", e.getClass().getSimpleName());
        }
    }

    private URI validarUrl(URI url) {
        String host = url.getHost();
        boolean local = host != null && Set.of("localhost", "127.0.0.1", "[::1]").contains(host);
        boolean protocolo = "https".equalsIgnoreCase(url.getScheme())
                || local && "http".equalsIgnoreCase(url.getScheme());
        if (host == null || !protocolo || url.getRawUserInfo() != null || url.getRawQuery() != null
                || url.getRawFragment() != null || !Set.of("", "/").contains(url.getRawPath())) {
            throw new IllegalArgumentException("Configura MADERPRO_URL_BASE con el origen HTTPS de MADERPRO.");
        }
        return url;
    }

    private record Mensaje(String from, List<String> to, String subject, String text) {}
}
