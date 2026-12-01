package sistema_maderera;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;
import sistema_maderera.entity.Empresa;
import sistema_maderera.entity.PlanComercial;
import sistema_maderera.entity.Usuario;
import sistema_maderera.repository.EmpresaRepository;
import sistema_maderera.repository.RecuperacionClaveRepository;
import sistema_maderera.repository.UsuarioRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:maderpro_recuperacion;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "maderpro.recuperacion.remitente=maderpro@example.test",
    "maderpro.recuperacion.clave-resend=clave-de-prueba",
    "maderpro.recuperacion.url-base=https://maderpro.example.test"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RecuperacionClaveIntegrationTests {
    private static final String USUARIO = "solicitante";
    private static final String EMAIL = "usuario@example.test";
    private static final String CLAVE_ACTUAL = "ClaveDePrueba1";
    private static final String CLAVE_NUEVA = "ClaveRenovada2";
    private static final Instant INICIO = Instant.parse("2026-11-30T20:00:00Z");
    private static final Pattern ENLACE = Pattern.compile(
            "https://maderpro\\.example\\.test/restablecer-clave\\?token=([A-Za-z0-9_-]{43})");
    private static Instant ahora = INICIO;
    private static MockRestServiceServer resend;
    private String tokenDelMensaje;

    @Autowired MockMvc mvc;
    @Autowired EmpresaRepository empresas;
    @Autowired UsuarioRepository usuarios;
    @Autowired RecuperacionClaveRepository recuperaciones;
    @Autowired PasswordEncoder encoder;

    @TestBean(name = "clienteResend", methodName = "clienteResendDePrueba", enforceOverride = true)
    private RestClient clienteResend;

    @TestBean(methodName = "relojDePrueba", enforceOverride = true)
    private Clock clock;

    @TestBean(name = "enviosRecuperacion", methodName = "enviosSincronos", enforceOverride = true)
    private TaskExecutor envios;

    static Clock relojDePrueba() {
        return new Clock() {
            public ZoneId getZone() { return ZoneId.of("America/Lima"); }
            public Clock withZone(ZoneId zona) { return Clock.fixed(ahora, zona); }
            public Instant instant() { return ahora; }
        };
    }

    static TaskExecutor enviosSincronos() {
        return new SyncTaskExecutor();
    }

    static RestClient clienteResendDePrueba() {
        var builder = RestClient.builder().baseUrl("https://api.resend.com");
        resend = MockRestServiceServer.bindTo(builder).build();
        return builder.build();
    }

    @BeforeEach
    void prepararCuenta() {
        ahora = INICIO;
        resend.reset();
        recuperaciones.deleteAll();
        usuarios.deleteAll();
        empresas.deleteAll();
        Empresa empresa = new Empresa();
        empresa.setNombreComercial("Empresa para recuperación");
        empresa.setPlanComercial(PlanComercial.PROFESIONAL);
        empresa.setEmail(EMAIL);
        empresas.save(empresa);

        Usuario cuenta = new Usuario();
        cuenta.setEmpresa(empresa);
        cuenta.setNombre("Cuenta de prueba");
        cuenta.setUsuario(USUARIO);
        cuenta.setRol("ADMINISTRADOR_GENERAL");
        cuenta.setPassword(encoder.encode(CLAVE_ACTUAL));
        usuarios.save(cuenta);
    }

    @Test
    void protegeElCorreoCorporativoYAnulaElEnlaceAlCambiarlo() throws Exception {
        esperarEnvio();
        solicitar(USUARIO, EMAIL);
        String token = tokenEnviado();
        MockHttpSession sesion = iniciarSesion();
        mvc.perform(get("/mi-cuenta").session(sesion)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Correo de recuperación"))));

        String correoNuevo = "empresa-nueva@example.test";
        mvc.perform(post("/configuracion").session(sesion).with(csrf())
                .param("nombreComercial", "Empresa para recuperación")
                .param("email", correoNuevo).param("claveActual", "incorrecta"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("confirma tu contraseña actual")));
        assertThat(cuenta().getEmpresa().getEmail()).isEqualTo(EMAIL);

        mvc.perform(post("/configuracion").session(sesion).with(csrf())
                .param("nombreComercial", "Empresa para recuperación")
                .param("email", correoNuevo).param("claveActual", CLAVE_ACTUAL))
                .andExpect(redirectedUrl("/configuracion"));
        assertThat(cuenta().getEmpresa().getEmail()).isEqualTo(correoNuevo);
        assertThat(recuperaciones.count()).isZero();
        comprobarEnlaceInvalido(token);
    }

    @Test
    void permiteSolicitarDuranteElBloqueoYConsumeElEnlaceAlCambiarLaClave() throws Exception {
        esperarEnvio();
        MockHttpSession navegador = new MockHttpSession();
        for (int intento = 1; intento <= 3; intento++) {
            mvc.perform(post("/login").session(navegador).with(csrf())
                    .param("usuario", USUARIO).param("password", "incorrecta"))
                    .andExpect(status().is(intento == 3 ? 429 : 401));
        }
        mvc.perform(get("/").session(navegador)).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/recuperar-clave\"")));
        mvc.perform(post("/recuperar-clave").session(navegador).with(csrf())
                .param("usuario", USUARIO).param("email", EMAIL))
                .andExpect(redirectedUrl("/recuperar-clave"))
                .andExpect(flash().attribute("solicitudRecibida", true));

        String token = tokenEnviado();
        assertThat(recuperaciones.findById(cuenta().getId()).orElseThrow().getHuellaToken())
                .hasSize(64).isNotEqualTo(token);
        mvc.perform(get("/restablecer-clave").param("token", token)).andExpect(status().isOk())
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(containsString("Cambiar contraseña")));
        mvc.perform(post("/restablecer-clave").param("token", token)
                .param("nueva", CLAVE_NUEVA).param("confirmacion", CLAVE_NUEVA))
                .andExpect(status().isForbidden());
        mvc.perform(post("/restablecer-clave").with(csrf()).param("token", token)
                .param("nueva", CLAVE_NUEVA).param("confirmacion", CLAVE_NUEVA))
                .andExpect(redirectedUrl("/?clave"));

        assertThat(encoder.matches(CLAVE_NUEVA, cuenta().getPassword())).isTrue();
        mvc.perform(post("/login").with(csrf()).param("usuario", USUARIO).param("password", CLAVE_ACTUAL))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/login").with(csrf()).param("usuario", USUARIO).param("password", CLAVE_NUEVA))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        comprobarEnlaceInvalido(token);
    }

    @Test
    void rechazaElEnlaceAlCumplirseQuinceMinutos() throws Exception {
        esperarEnvio();
        solicitar(USUARIO, EMAIL);
        String token = tokenEnviado();
        ahora = INICIO.plusSeconds(15 * 60L);
        comprobarEnlaceInvalido(token);
        assertThat(encoder.matches(CLAVE_ACTUAL, cuenta().getPassword())).isTrue();
    }

    @Test
    void devuelveLaMismaConfirmacionParaDatosErradosYOtrosRoles() throws Exception {
        Usuario contador = new Usuario();
        contador.setEmpresa(cuenta().getEmpresa());
        contador.setNombre("Contador de prueba");
        contador.setUsuario("contador");
        contador.setRol("CONTADOR");
        contador.setPassword(encoder.encode(CLAVE_ACTUAL));
        usuarios.save(contador);

        solicitar("desconocido", EMAIL);
        solicitar(USUARIO, "otro@example.test");
        solicitar("contador", EMAIL);
        resend.verify();
        assertThat(recuperaciones.count()).isZero();
    }

    private MockHttpSession iniciarSesion() throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf())
                .param("usuario", USUARIO).param("password", CLAVE_ACTUAL))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private Usuario cuenta() {
        return usuarios.findByUsuarioIgnoreCase(USUARIO).orElseThrow();
    }

    private void solicitar(String usuario, String email) throws Exception {
        mvc.perform(post("/recuperar-clave").with(csrf()).param("usuario", usuario).param("email", email))
                .andExpect(redirectedUrl("/recuperar-clave"))
                .andExpect(flash().attribute("solicitudRecibida", true));
    }

    private String tokenEnviado() {
        resend.verify();
        return tokenDelMensaje;
    }

    private void esperarEnvio() {
        resend.expect(MockRestRequestMatchers.requestTo("https://api.resend.com/emails"))
                .andExpect(MockRestRequestMatchers.method(HttpMethod.POST))
                .andExpect(MockRestRequestMatchers.header("Authorization", "Bearer clave-de-prueba"))
                .andExpect(MockRestRequestMatchers.jsonPath("$.from").value("maderpro@example.test"))
                .andExpect(MockRestRequestMatchers.jsonPath("$.to[0]").value(EMAIL))
                .andExpect(MockRestRequestMatchers.jsonPath("$.subject").value("MADERPRO | Recupera tu contraseña"))
                .andExpect(request -> {
                    var datos = ENLACE.matcher(((MockClientHttpRequest) request).getBodyAsString());
                    assertThat(datos.find()).isTrue();
                    tokenDelMensaje = datos.group(1);
                })
                .andRespond(withSuccess("{\"id\":\"mensaje-de-prueba\"}", MediaType.APPLICATION_JSON));
    }

    private void comprobarEnlaceInvalido(String token) throws Exception {
        mvc.perform(post("/restablecer-clave").with(csrf()).param("token", token)
                .param("nueva", "OtraClaveValida3").param("confirmacion", "OtraClaveValida3"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("El enlace es inválido, venció o ya se usó")));
    }
}
