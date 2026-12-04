package sistemaimpresion.sistema;

import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;

import sistemaimpresion.estadisticas.Estadisticas;
import sistemaimpresion.estadisticas.Registro;
import sistemaimpresion.modelo.SolicitudImpresion;
import sistemaimpresion.modelo.TrabajoImpresion;
import sistemaimpresion.sincronizacion.ColaImpresion;
import sistemaimpresion.sincronizacion.MensajeImpresion;
import sistemaimpresion.sincronizacion.MensajesImpresion;
import sistemaimpresion.sincronizacion.OperacionesAtomicas;
import sistemaimpresion.sincronizacion.TipoMensaje;

/**
 * Recibe las solicitudes del canal, las valida, evita duplicados, crea los trabajos
 * y los agrega a la cola. Es el único productor de la cola y quien la cierra.
 */
public class ServidorImpresion implements Runnable {

    private final MensajesImpresion canalEntrada;
    private final ColaImpresion colaImpresion;
    private final Registro registro;
    private final Estadisticas estadisticas;
    private final OperacionesAtomicas operaciones;
    private final Set<String> identificadoresAceptados = new HashSet<>(); // solo la usa el hilo del servidor
	private final List<TrabajoImpresion> trabajosCreados = new ArrayList<>(); // solo la escribe el hilo del servidor
    private volatile boolean activo = true;

    private boolean colaCerrada; // protegida por synchronized (ver cerrarCola)
    private volatile boolean interrumpido;
    private volatile boolean falloInesperado;

    public ServidorImpresion(MensajesImpresion canalEntrada, ColaImpresion colaImpresion,
                             Registro registro, Estadisticas estadisticas, OperacionesAtomicas operaciones) {
        if (canalEntrada == null || colaImpresion == null || registro == null
                || estadisticas == null || operaciones == null) {
            throw new IllegalArgumentException("Todos los componentes del servidor son obligatorios");
        }
        this.canalEntrada = canalEntrada;
        this.colaImpresion = colaImpresion;
        this.registro = registro;
        this.estadisticas = estadisticas;
        this.operaciones = operaciones;
    }

    public void ejecutar() {
        try {
            while (activo) {
                MensajeImpresion mensaje = esperarMensaje();
                if (mensaje.getTipo() == TipoMensaje.FIN_USUARIOS) {
                    detenerServidor(); // los mensajes anteriores ya se procesaron (orden FIFO)
                } else {
                    recibirSolicitud(mensaje.getSolicitud());
                }
            }
        } catch (RuntimeException e) {
            falloInesperado = true;
            registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                    "Error inesperado en el servidor: " + e);
        } finally {
            // Si el servidor terminó sin cerrar la cola, se cierra para no dejar bloqueada a la impresora
            cerrarCola("La cola se cierra porque el servidor terminó antes de recibir FIN_USUARIOS");
            estadisticas.registrarTiempoCPU();
            if (interrumpido) {
                Thread.currentThread().interrupt(); // se restaura la bandera al terminar
            }
        }
    }

    @Override
    public void run() {
        ejecutar();
    }

    /** Espera el siguiente mensaje. Una interrupción se registra y se sigue procesando el canal. */
    private MensajeImpresion esperarMensaje() {
        while (true) {
            try {
                return canalEntrada.recibirMensaje();
            } catch (InterruptedException e) {
                interrumpido = true;
                registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                        "Servidor interrumpido mientras esperaba mensajes");
            }
        }
    }

    /** Cuenta la solicitud, la valida, descarta duplicados y, si es válida, la registra y la encola. */
    public void recibirSolicitud(SolicitudImpresion solicitud) {
        operaciones.incrementarSolicitudesRecibidas();

        String idSolicitud = solicitud == null ? null : solicitud.getIdSolicitud();
        String idUsuario = solicitud == null ? null : solicitud.getIdUsuario();

        String motivo = validar(solicitud);
        if (motivo != null) {
            registro.registrarOperacion(Registro.SOLICITUD_INVALIDA, idSolicitud, idUsuario,
                    "Solicitud rechazada: " + motivo);
            return;
        }
        if (identificadoresAceptados.contains(idSolicitud)) {
            operaciones.incrementarSolicitudesDuplicadas();
            registro.registrarOperacion(Registro.SOLICITUD_DUPLICADA, idSolicitud, idUsuario,
                    "Identificador repetido: la solicitud se descarta");
            return;
        }
        registrarSolicitud(solicitud);
        agregarTrabajo(solicitud);
    }

    private String validar(SolicitudImpresion solicitud) {
        if (solicitud == null) {
            return "la solicitud es nula";
        }
        if (esVacio(solicitud.getIdSolicitud())) {
            return "identificador vacío";
        }
        if (esVacio(solicitud.getIdUsuario())) {
            return "usuario vacío";
        }
        if (esVacio(solicitud.getNombreDocumento())) {
            return "nombre de documento vacío";
        }
        int paginas = solicitud.getNumeroPaginas();
        if (paginas < ConfiguracionSimulacion.PAGINAS_MINIMAS_PERMITIDAS
                || paginas > ConfiguracionSimulacion.PAGINAS_MAXIMAS_PERMITIDAS) {
            return "número de páginas fuera de rango (" + paginas + ")";
        }
        return null;
    }

    private static boolean esVacio(String texto) {
        return texto == null || texto.isBlank();
    }

    /** Guarda el identificador (para detectar duplicados) y registra el evento. */
    public void registrarSolicitud(SolicitudImpresion solicitud) {
        identificadoresAceptados.add(solicitud.getIdSolicitud());
        registro.registrarOperacion(Registro.SOLICITUD_RECIBIDA, solicitud.getIdSolicitud(),
                solicitud.getIdUsuario(), "Solicitud válida de " + solicitud.getNumeroPaginas() + " páginas");
    }

    /** Crea el trabajo, lo cuenta como aceptado y lo agrega a la cola (puede esperar si está llena). */
    public void agregarTrabajo(SolicitudImpresion solicitud) {
        TrabajoImpresion trabajo = new TrabajoImpresion(solicitud);
		trabajosCreados.add(trabajo);
        operaciones.incrementarTrabajosAceptados();
        registro.registrarOperacion(Registro.TRABAJO_ACEPTADO, trabajo.getIdTrabajo(),
                trabajo.getIdUsuario(), "Trabajo creado a partir de la solicitud");
        try {
            if (!colaImpresion.agregarTrabajo(trabajo)) {
                fallarTrabajo(trabajo, "La cola de impresión estaba cerrada");
            }
        } catch (InterruptedException e) {
            // Se consume la interrupción: este trabajo falla y el servidor sigue con el canal
            interrumpido = true;
            registro.registrarOperacion(Registro.INTERRUPCION, trabajo.getIdTrabajo(),
                    trabajo.getIdUsuario(), "Servidor interrumpido mientras esperaba espacio en la cola");
            fallarTrabajo(trabajo, "Servidor interrumpido antes de ingresar el trabajo a la cola");
        }
    }

    private void fallarTrabajo(TrabajoImpresion trabajo, String motivo) {
        trabajo.marcarFallido(motivo);
        operaciones.incrementarTrabajosFallidos();
        registro.registrarOperacion(Registro.TRABAJO_FALLIDO, trabajo.getIdTrabajo(),
                trabajo.getIdUsuario(), motivo);
    }

    /** Detiene el servidor y cierra la cola de impresión. */
    public void detenerServidor() {
        activo = false;
        cerrarCola("Se recibió FIN_USUARIOS: se cierra la cola de impresión");
    }

    private synchronized void cerrarCola(String descripcion) {
        if (!colaCerrada) {
            colaCerrada = true;
            colaImpresion.cerrar();
            registro.registrarOperacion(Registro.COLA_CERRADA, null, null, descripcion);
        }
    }
	
	/** Copia de los trabajos creados. Solo es segura de llamar después de que el hilo del servidor terminó. */
	public List<TrabajoImpresion> obtenerTrabajosAceptados() {
    return new ArrayList<>(trabajosCreados);
	}

    /** true si hubo una interrupción o un error inesperado. */
    public boolean huboFallo() { return interrumpido || falloInesperado; }
}