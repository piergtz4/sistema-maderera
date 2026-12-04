package sistema_maderera.config;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import sistema_maderera.security.SesionVigenteFilter;
import sistema_maderera.service.UsuarioService;
import sistema_maderera.service.SedeContexto;
import sistema_maderera.service.AccesoSedeService;
import sistema_maderera.security.GestionSedeFilter;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import sistema_maderera.security.AutenticacionConLimiteIntentos;
import sistema_maderera.service.IntentosInicioSesionService;
import sistema_maderera.security.InicioSesionBloqueadoException;
import sistema_maderera.security.VerificacionTotpPendiente;
import sistema_maderera.service.VerificacionTotpService;

@Configuration
public class SecurityConfig {
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityContextRepository contextosEmpresa() {
        return new DelegatingSecurityContextRepository(new RequestAttributeSecurityContextRepository(),
                new HttpSessionSecurityContextRepository());
    }

    @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http, UsuarioService usuarios,
            SedeContexto sedes, AccesoSedeService accesos, PasswordEncoder encoder,
            IntentosInicioSesionService intentos, VerificacionTotpService totp,
            @Qualifier("contextosEmpresa") SecurityContextRepository contextos) throws Exception {
                var proveedor = new DaoAuthenticationProvider(usuarios);
                proveedor.setPasswordEncoder(encoder);
                var autenticacion = new AutenticacionConLimiteIntentos(
                new ProviderManager(proveedor), intentos, "empresa");
                http.headers(headers -> headers
                    .contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; object-src 'none'; base-uri 'self'; "
                        + "frame-ancestors 'none'; form-action 'self'")));
        http.authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/", "/login", "/recuperar-clave", "/restablecer-clave",
                        "/error", "/css/**", "/js/**", "/img/**").permitAll()
                .requestMatchers("/verificar-acceso").hasAuthority(VerificacionTotpPendiente.AUTORIDAD)
                .requestMatchers("/configuracion/**").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers("/sedes", "/sedes/**").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers("/usuarios", "/usuarios/**").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers(HttpMethod.POST, "/clientes/*/estado").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers(HttpMethod.POST, "/proveedores/*/estado").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers("/compras", "/compras/**", "/proveedores", "/proveedores/**")
                    .hasAnyRole("ADMINISTRADOR_GENERAL", "ADMINISTRADOR", "CONTADOR")
                .requestMatchers("/clientes", "/clientes/**", "/ventas", "/ventas/**")
                    .hasAnyRole("ADMINISTRADOR_GENERAL", "ADMINISTRADOR")
                .requestMatchers("/transferencias", "/transferencias/**").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers("/seleccionar-sede", "/sede-trabajo").hasAnyRole("ADMINISTRADOR_GENERAL", "ADMINISTRADOR", "CONTADOR")
                .requestMatchers(HttpMethod.POST, "/productos/*/inventario")
                    .hasAnyRole("ADMINISTRADOR_GENERAL", "ADMINISTRADOR")
                .requestMatchers(HttpMethod.POST, "/categorias/**", "/productos/**")
                    .hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers(HttpMethod.POST, "/movimientos").denyAll()
                .requestMatchers(HttpMethod.POST, "/inventario/**").denyAll()
                .requestMatchers("/categorias/nueva", "/categorias/editar/**",
                        "/productos/nuevo").hasRole("ADMINISTRADOR_GENERAL")
                .requestMatchers("/productos/editar/**")
                    .hasAnyRole("ADMINISTRADOR_GENERAL", "ADMINISTRADOR")
                .anyRequest().hasAnyRole(
                    "ADMINISTRADOR_GENERAL", "ADMINISTRADOR", "CONTADOR"))
            .authenticationManager(solicitud -> totp.exigirCodigo(autenticacion.authenticate(solicitud)))
            .securityContext(seguridad -> seguridad.securityContextRepository(contextos))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/")))
            .requestCache(cache -> cache.disable())
            .formLogin(form -> form
                .loginPage("/")
                .loginProcessingUrl("/login")
                .usernameParameter("usuario")
                .authenticationDetailsSource(request -> {
                    request.getSession();
                    return new WebAuthenticationDetails(request);
                })
                .successHandler((request, response, authentication) -> {
                    response.setContentType("application/json;charset=UTF-8");
                    if (authentication instanceof VerificacionTotpPendiente) {
                        response.getWriter().write("{\"success\":true,\"redirect\":\"/verificar-acceso\"}");
                    } else {
                        response.getWriter().write("{\"success\":true,\"message\":\"Inicio de sesión correcto.\"}");
                    }
                })
                .failureHandler((request, response, exception) -> {
                if (exception instanceof InicioSesionBloqueadoException bloqueo) {
                    long segundos = Math.max(1, (bloqueo.getTiempoRestante().toMillis() + 999) / 1000);
                    long minutos = (segundos + 59) / 60;
                    String espera = minutos == 1 ? "1 minuto" : minutos + " minutos";

                    response.setStatus(429);
                    response.setHeader("Retry-After", Long.toString(segundos));
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                            "{\"success\":false,\"message\":\"Demasiados intentos. Vuelve a intentarlo en "
                                    + espera + ".\"}");
                    return;
                }
                    response.setStatus(401);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"success\":false,\"message\":"
                            + "\"El usuario o la contraseña son incorrectos.\"}");
                }))
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"));
        http.addFilterBefore(new SesionVigenteFilter(usuarios), AuthorizationFilter.class);
        http.addFilterAfter(new GestionSedeFilter(sedes, accesos), AuthorizationFilter.class);
        return http.build();
    }
}
