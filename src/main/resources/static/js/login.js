document.addEventListener("DOMContentLoaded", () => {
    const form = document.getElementById("loginForm");
    const message = document.getElementById("loginMessage");
    const bloqueo = document.getElementById("loginBloqueo");
    const reloj = document.getElementById("loginTiempoRestante");
    const password = document.getElementById("password");
    const toggle = document.getElementById("passwordToggle");
    const button = form.querySelector('button[type="submit"]');
    let finBloqueo = 0;
    let intervaloBloqueo;

    function mostrarMensaje(texto, esError = true) {
        message.textContent = texto;
        message.classList.toggle("success", !esError);
        message.hidden = false;
    }

    function actualizarReloj() {
        const segundos = Math.ceil((finBloqueo - performance.now()) / 1000);
        if (segundos <= 0) {
            window.clearInterval(intervaloBloqueo);
            finBloqueo = 0;
            bloqueo.hidden = true;
            button.disabled = false;
            mostrarMensaje("Ya puedes volver a intentar iniciar sesión.", false);
            return;
        }

        const minutos = Math.floor(segundos / 60);
        reloj.textContent = `${minutos}:${String(segundos % 60).padStart(2, "0")}`;
    }

    function iniciarCuentaRegresiva(milisegundos) {
        if (!Number.isFinite(milisegundos) || milisegundos <= 0) return false;

        window.clearInterval(intervaloBloqueo);
        finBloqueo = performance.now() + milisegundos;
        button.disabled = true;
        message.hidden = true;
        bloqueo.hidden = false;
        intervaloBloqueo = window.setInterval(actualizarReloj, 1000);
        actualizarReloj();
        return true;
    }

    const url = new URL(window.location.href);
    const parametros = url.searchParams;
    if (parametros.has("logout")) {
        mostrarMensaje("Sesión cerrada correctamente.", false);
        parametros.delete("logout");
        window.history.replaceState(window.history.state, "", url);
    }
    if (parametros.has("clave")) mostrarMensaje("Contraseña actualizada. Inicia sesión de nuevo.", false);
    if (parametros.has("cuenta")) mostrarMensaje("Cuenta actualizada. Inicia sesión de nuevo.", false);
    if (parametros.has("totp")) mostrarMensaje("Verificación en dos pasos activada. Inicia sesión de nuevo.", false);
    if (parametros.has("verificacionVencida")) mostrarMensaje("La verificación venció. Inicia sesión de nuevo.");
    if (parametros.has("sesion")) mostrarMensaje("Tu sesión terminó porque cambió tu cuenta. Inicia sesión de nuevo.");
    iniciarCuentaRegresiva(Number(form.dataset.bloqueoRestanteMs));

    toggle.addEventListener("click", () => {
        const visible = password.type === "password";
        password.type = visible ? "text" : "password";
        toggle.setAttribute("aria-pressed", String(visible));
        toggle.setAttribute("aria-label", visible ? "Ocultar contraseña" : "Mostrar contraseña");
    });

    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        if (button.disabled) return;
        const usuario = document.getElementById("usuario").value.trim();
        if (!usuario || !password.value) {
            mostrarMensaje("Ingresa tu usuario y contraseña.");
            return;
        }

        // FormData incluye el token CSRF generado por Thymeleaf.
        const datos = new URLSearchParams(new FormData(form));
        datos.set("usuario", usuario);
        message.hidden = true;
        button.disabled = true;
        form.setAttribute("aria-busy", "true");
        try {
            const response = await fetch(form.action, {
                method: "POST",
                headers: { Accept: "application/json" },
                body: datos
            });
            if (response.status === 403) {
                mostrarMensaje("La sesión del formulario venció. Recarga la página e intenta nuevamente.");
                return;
            }
            if (response.status === 429 && iniciarCuentaRegresiva(Number(response.headers.get("Retry-After")) * 1000)) {
                return;
            }
            const resultado = await response.json();
            if (response.ok && resultado.success) {
                window.location.assign(resultado.redirect || "/dashboard");
                return;
            }
            mostrarMensaje(resultado.message || "No se pudo iniciar sesión.");
        } catch {
            mostrarMensaje("No se pudo conectar con el servidor. Intenta nuevamente.");
        } finally {
            button.disabled = finBloqueo > 0;
            form.removeAttribute("aria-busy");
        }
    });
});
