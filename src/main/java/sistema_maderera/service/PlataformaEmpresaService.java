package sistema_maderera.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import sistema_maderera.entity.Empresa;
import sistema_maderera.dto.EmpresaForm;
import sistema_maderera.dto.PlataformaEmpresaForm;
import sistema_maderera.dto.SedeForm;
import sistema_maderera.dto.UsuarioForm;
import sistema_maderera.dto.PlanEmpresaForm;
import sistema_maderera.exception.ReglaNegocioException;
import sistema_maderera.exception.RecursoNoEncontradoException;
import sistema_maderera.repository.EmpresaRepository;
import sistema_maderera.repository.AdministradorPlataformaRepository;
import sistema_maderera.repository.RecuperacionClaveRepository;

@Service
@Transactional(readOnly = true)
public class PlataformaEmpresaService {

    private final EmpresaRepository empresas;
    private final SedeService sedes;
    private final UsuarioGestionService usuarios;
    private final ValidacionService validacion;
    private final PlanEmpresaService planes;
    private final AdministradorPlataformaRepository administradores;
    private final RecuperacionClaveRepository recuperaciones;
    private final PasswordEncoder encoder;

    public PlataformaEmpresaService(EmpresaRepository empresas, SedeService sedes,
            UsuarioGestionService usuarios, ValidacionService validacion, PlanEmpresaService planes,
            AdministradorPlataformaRepository administradores, RecuperacionClaveRepository recuperaciones,
            PasswordEncoder encoder) {
        this.empresas = empresas;
        this.sedes = sedes;
        this.usuarios = usuarios;
        this.validacion = validacion;
        this.planes = planes;
        this.administradores = administradores;
        this.recuperaciones = recuperaciones;
        this.encoder = encoder;
    }

    public List<Empresa> listar() {
        return empresas.findAllByOrderByNombreComercialAsc();
    }

    public List<Empresa> listar(Boolean activas) {
        return activas == null ? listar() : empresas.findByEstadoOrderByNombreComercialAsc(activas);
    }

    public EmpresaForm formulario(Long id) {
        Empresa empresa = buscar(id);
        EmpresaForm form = new EmpresaForm();
        form.setNombreComercial(empresa.getNombreComercial());
        form.setRazonSocial(empresa.getRazonSocial());
        form.setRuc(empresa.getRuc());
        form.setEmail(empresa.getEmail());
        form.setTelefono(empresa.getTelefono());
        form.setDireccion(empresa.getDireccion());
        return form;
    }

    @Transactional
    public Empresa editar(Long id, EmpresaForm form, Long actorId, String claveActual) {
        validacion.validar(form);
        Empresa empresa = bloquear(id);
        validarRuc(form.getRuc(), id);
        String correo = form.getEmail() == null ? empresa.getEmail() : limpiar(form.getEmail());
        if (!Objects.equals(empresa.getEmail(), correo)) {
            var actor = administradores.findById(actorId).filter(admin -> Boolean.TRUE.equals(admin.getEstado()))
                    .orElseThrow(() -> new ReglaNegocioException("Tu cuenta de plataforma debe estar activa."));
            if (claveActual == null || claveActual.getBytes(StandardCharsets.UTF_8).length > 72
                    || !encoder.matches(claveActual, actor.getPassword())) {
                throw new ReglaNegocioException("Para cambiar el correo de la empresa, confirma tu contraseña de plataforma.");
            }
            empresa.setEmail(correo);
            recuperaciones.invalidarPorEmpresa(id);
        }
        aplicarDatos(empresa, form);
        return empresas.saveAndFlush(empresa);
    }

    @Transactional
    public void cambiarEstado(Long id, boolean activo) {
        Empresa empresa = bloquear(id);
        if (Boolean.TRUE.equals(empresa.getEstado()) != activo) {
            empresa.setEstado(activo);
            empresa.setVersionAcceso(empresa.getVersionAcceso() + 1);
        }
    }

    @Transactional
    public Empresa crear(PlataformaEmpresaForm form) {
        validacion.validar(form);
        var datos = form.getEmpresa();
        validarRuc(datos.getRuc(), null);

        var contrato = new PlanEmpresaForm();
        contrato.setPlan(form.getPlan());
        contrato.setPeriodicidad(form.getPeriodicidad());
        contrato.setSedesAdicionales(form.getSedesAdicionales());
        contrato.setUsuariosAdicionales(form.getUsuariosAdicionales());
        var resumen = planes.calcular(contrato);

        Empresa empresa = new Empresa();
        aplicarDatos(empresa, datos);
        empresa.setEmail(limpiar(datos.getEmail()));
        empresa.setPlanComercial(resumen.plan());
        empresa.setPeriodicidadPlan(resumen.periodicidad());
        empresa.setSedesAdicionales(resumen.sedesAdicionales());
        empresa.setUsuariosAdicionales(resumen.usuariosAdicionales());
        empresas.saveAndFlush(empresa);

        SedeForm sede = new SedeForm();
        sede.setNombre(form.getSede().getNombre());
        sede.setDepartamento(form.getSede().getDepartamento());
        sede.setProvincia(form.getSede().getProvincia());
        sede.setDistrito(form.getSede().getDistrito());
        sede.setDireccion(form.getSede().getDireccion());
        sede.setTelefono(form.getSede().getTelefono());
        sede.setCodigoDocumentos(1);
        sedes.guardar(empresa.getId(), sede);

        UsuarioForm administrador = new UsuarioForm();
        administrador.setNombre(form.getNombreAdministrador());
        administrador.setUsuario(form.getUsuario());
        administrador.setPassword(form.getPassword());
        administrador.setConfirmarPassword(form.getConfirmarPassword());
        administrador.setRol("ADMINISTRADOR_GENERAL");
        usuarios.guardar(empresa.getId(), null, administrador);
        return empresa;
    }

    private Empresa buscar(Long id) {
        return empresas.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada."));
    }

    private Empresa bloquear(Long id) {
        return empresas.bloquearParaUsuarios(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Empresa no encontrada."));
    }

    private void validarRuc(String ruc, Long id) {
        if (ruc == null || ruc.isBlank()) {
            throw new ReglaNegocioException("RUC: Campo obligatorio.");
        }
        if (id == null ? empresas.existsByRuc(ruc) : empresas.existsByRucAndIdNot(ruc, id)) {
            throw new ReglaNegocioException("Ese RUC ya pertenece a una empresa registrada.");
        }
    }

    private void aplicarDatos(Empresa empresa, EmpresaForm form) {
        empresa.setNombreComercial(limpiar(form.getNombreComercial()));
        empresa.setRazonSocial(limpiar(form.getRazonSocial()));
        empresa.setRuc(form.getRuc());
        empresa.setTelefono(limpiar(form.getTelefono()));
        empresa.setDireccion(limpiar(form.getDireccion()));
    }

    private String limpiar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim().replaceAll("\\s+", " ");
    }
}
