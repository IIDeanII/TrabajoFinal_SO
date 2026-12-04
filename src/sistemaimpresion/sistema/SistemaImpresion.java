package sistemaimpresion.sistema;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import sistemaimpresion.estadisticas.Estadisticas;
import sistemaimpresion.estadisticas.Registro;
import sistemaimpresion.estadisticas.ResultadoPrueba;
import sistemaimpresion.sincronizacion.ColaImpresion;
import sistemaimpresion.sincronizacion.ColaMonitor;
import sistemaimpresion.sincronizacion.ColaMutex;
import sistemaimpresion.sincronizacion.ColaSemaforos;
import sistemaimpresion.sincronizacion.ColaSpinlock;
import sistemaimpresion.sincronizacion.MensajesImpresion;
import sistemaimpresion.sincronizacion.OperacionesAtomicas;
import sistemaimpresion.modelo.TrabajoImpresion;

/**
 * Coordina el ciclo de vida de UNA simulación. Cada objeto crea sus propios
 * componentes (cola, canal, servidor, impresora, estadísticas, registro y contadores).
 * Orden de uso: configurarSimulacion, inicializarComponentes, iniciarSimulacion,
 * esperarFinalizacion, finalizarSimulacion y mostrarResultados.
 * No implementa los mecanismos de sincronización ni realiza la impresión.
 */
public class SistemaImpresion {

    public static final String MECANISMO_SEMAFOROS = "Semáforos";
    public static final String MECANISMO_MONITORES = "Monitores";
    public static final String MECANISMO_MUTEX = "Mutex";
    public static final String MECANISMO_SPINLOCKS = "Spinlocks";
    public static final List<String> MECANISMOS_COLA = List.of(
            MECANISMO_SEMAFOROS, MECANISMO_MONITORES, MECANISMO_MUTEX, MECANISMO_SPINLOCKS);

    private final ConfiguracionSimulacion configuracion;
    private final String mecanismo;
    private final Path carpetaRaiz;

    private String idSimulacion;
    private ColaImpresion colaSeleccionada;
    private Registro registro;
    private OperacionesAtomicas operaciones;
    private Estadisticas estadisticas;
    private MensajesImpresion canal;
    private List<Usuario> usuarios;
    private ServidorImpresion servidor;
    private Impresora impresora;
    private List<Thread> hilosUsuarios;
    private Thread hiloServidor;
    private Thread hiloImpresora;

    private boolean configurada;
    private boolean inicializada;
    private boolean iniciada;
    private boolean esperada;
    private boolean finalizada;
    private volatile boolean interrumpida;

    public SistemaImpresion(ConfiguracionSimulacion configuracion, String mecanismo) {
        this(configuracion, mecanismo, Registro.RAIZ_PREDETERMINADA);
    }

    public SistemaImpresion(ConfiguracionSimulacion configuracion, String mecanismo, Path carpetaRaiz) {
        if (configuracion == null || carpetaRaiz == null) {
            throw new IllegalArgumentException("La configuración y la carpeta de registros son obligatorias");
        }
        if (!MECANISMOS_COLA.contains(mecanismo)) {
            throw new IllegalArgumentException("Mecanismo no válido: " + mecanismo);
        }
        this.configuracion = configuracion;
        this.mecanismo = mecanismo;
        this.carpetaRaiz = carpetaRaiz;
    }

    /** Crea la cola del mecanismo indicado. */
    public static ColaImpresion crearCola(String mecanismo, int capacidad) {
        return switch (mecanismo) {
            case MECANISMO_SEMAFOROS -> new ColaSemaforos(capacidad);
            case MECANISMO_MONITORES -> new ColaMonitor(capacidad);
            case MECANISMO_MUTEX -> new ColaMutex(capacidad);
            case MECANISMO_SPINLOCKS -> new ColaSpinlock(capacidad);
            default -> throw new IllegalArgumentException("Mecanismo no válido: " + mecanismo);
        };
    }

    /** Valida la configuración, asigna el id de simulación y crea el registro y la cola. */
    public void configurarSimulacion() throws IOException {
        List<String> errores = configuracion.validarConfiguracion();
        if (!errores.isEmpty()) {
            throw new IllegalStateException("Configuración inválida: " + String.join(" ", errores));
        }
        idSimulacion = Registro.siguienteIdSimulacion(carpetaRaiz);
        registro = new Registro(carpetaRaiz, idSimulacion);
        registro.crearCarpetaSimulacion();
        colaSeleccionada = crearCola(mecanismo, configuracion.getCapacidadCola());
        configurada = true;
    }

    /** Crea instancias nuevas de contadores, estadísticas, canal, usuarios, servidor e impresora. */
    public void inicializarComponentes() {
        exigir(configurada, "Primero hay que llamar a configurarSimulacion()");
        exigir(!iniciada, "La simulación ya se inició");
        operaciones = new OperacionesAtomicas();
        estadisticas = new Estadisticas(operaciones);
        canal = new MensajesImpresion();

        usuarios = new ArrayList<>();
        for (int i = 1; i <= configuracion.getCantidadUsuarios(); i++) {
            usuarios.add(new Usuario(i, configuracion.getDocumentosPorUsuario(),
                    canal, configuracion, operaciones));
        }
        servidor = new ServidorImpresion(canal, colaSeleccionada, registro, estadisticas, operaciones);
        impresora = new Impresora("IMP-1", "Impresora 1", configuracion.getTiempoPorPagina(),
                colaSeleccionada, estadisticas, registro, operaciones);
        inicializada = true;
    }

    /** Bloquea la configuración, empieza a medir y arranca los hilos (vuelve de inmediato). */
    public void iniciarSimulacion() {
        exigir(inicializada, "Primero hay que llamar a inicializarComponentes()");
        exigir(!iniciada, "La simulación ya se inició");
        configuracion.bloquear();
        try {
            estadisticas.iniciarMedicion();
            registro.registrarOperacion(Registro.SIMULACION_INICIADA, null, null,
                    idSimulacion + " con " + mecanismo + ": " + configuracion.getCantidadUsuarios()
                            + " usuarios x " + configuracion.getDocumentosPorUsuario()
                            + " documentos, cola de " + configuracion.getCapacidadCola());

            hilosUsuarios = new ArrayList<>();
            for (Usuario usuario : usuarios) {
                hilosUsuarios.add(new Thread(usuario, "Usuario-" + usuario.getIdUsuario()));
            }
            hiloServidor = new Thread(servidor, "Servidor");
            hiloImpresora = new Thread(impresora, "Impresora");

            hiloImpresora.start();
            hiloServidor.start();
            for (Thread hilo : hilosUsuarios) {
                hilo.start();
            }
            iniciada = true;
        } catch (RuntimeException e) {
            configuracion.desbloquear();
            throw e;
        }
    }

    /**
     * Interrumpe la simulación: detiene la generación de solicitudes e interrumpe la impresora.
     * Se llama desde el hilo principal después de iniciarSimulacion() y antes de esperarFinalizacion().
     */
    public void interrumpirSimulacion() {
        exigir(iniciada && !esperada, "La simulación no está en ejecución");
        registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                "Se interrumpe la simulación: se detiene la generación de solicitudes y se interrumpe la impresora");
        detenerGeneracion();
        hiloImpresora.interrupt();
    }

    /** Cierre controlado: usuarios, FIN_USUARIOS, servidor e impresora. */
    public void esperarFinalizacion() {
        exigir(iniciada, "La simulación no se ha iniciado");
        exigir(!esperada, "Ya se esperó la finalización");

        for (Thread hilo : hilosUsuarios) {
            unirse(hilo);
        }
        canal.enviarFinUsuarios();
        registro.registrarOperacion("FIN_USUARIOS", null, null,
                "Todos los usuarios terminaron: se envía FIN_USUARIOS al servidor");
        unirse(hiloServidor);
        unirse(hiloImpresora);
        esperada = true;
    }

    /** Espera a un hilo. Si interrumpen al hilo principal, detiene la generación y sigue esperando. */
    private void unirse(Thread hilo) {
        while (hilo.isAlive()) {
            try {
                hilo.join();
            } catch (InterruptedException e) {
                registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                        "El hilo principal fue interrumpido: se detiene la generación de solicitudes");
                detenerGeneracion();
            }
        }
    }

    private void detenerGeneracion() {
        interrumpida = true;
        for (Thread hilo : hilosUsuarios) {
            hilo.interrupt();
        }
    }

    /** Termina la medición y registra el estado final de la cola. Libera la configuración. */
    public void finalizarSimulacion() {
        exigir(esperada, "Primero hay que llamar a esperarFinalizacion()");
        exigir(!finalizada, "La simulación ya se finalizó");
        try {
            estadisticas.finalizarMedicion();
            // Los pendientes se miden directamente: lo que quedó en la cola
            estadisticas.registrarEstadoFinalCola(colaSeleccionada.cantidadTrabajos(),
                    colaSeleccionada.obtenerOcupacionMaxima());
            registro.registrarOperacion(Registro.SIMULACION_FINALIZADA, null, null,
                    huboFallo() ? "Simulación terminada con interrupción o fallos" : "Simulación terminada con cierre normal");
        } finally {
            finalizada = true;
            configuracion.desbloquear();
        }
    }

    public void mostrarResultados() {
        exigir(finalizada, "Primero hay que llamar a finalizarSimulacion()");
        System.out.println("=== " + idSimulacion + " | Mecanismo: " + mecanismo + " ===");
        System.out.println(huboFallo()
                ? "Estado: INTERRUMPIDA o con fallos (la prueba no puede considerarse exitosa)"
                : "Estado: cierre normal");
        estadisticas.mostrarResumen();
    }

    /** Arma el ResultadoPrueba con las mediciones. La evaluación de criterios la completa GestorPruebas. */
    public ResultadoPrueba obtenerResultado(String idPrueba, int repeticion) {
        exigir(finalizada, "Primero hay que llamar a finalizarSimulacion()");
        return estadisticas.obtenerResultados(idPrueba, idSimulacion, mecanismo,
                repeticion, configuracion.getCantidadUsuarios());
    }
	
	/** Trabajos aceptados por el servidor, con su estado final. Solo después de finalizarSimulacion(). */
	public List<TrabajoImpresion> obtenerTrabajosAceptados() {
    exigir(finalizada, "Primero hay que llamar a finalizarSimulacion()");
    return servidor.obtenerTrabajosAceptados();
	}

    /** true si hubo una interrupción o un error en algún hilo. */
    public boolean huboFallo() {
        return interrumpida
                || (servidor != null && servidor.huboFallo())
                || (impresora != null && impresora.huboFallo());
    }

    public String getIdSimulacion() { return idSimulacion; }
    public String getMecanismo() { return mecanismo; }
    public ConfiguracionSimulacion getConfiguracion() { return configuracion; }
    public ColaImpresion getColaSeleccionada() { return colaSeleccionada; }
    public OperacionesAtomicas getOperaciones() { return operaciones; }
    public Estadisticas getEstadisticas() { return estadisticas; }
    public Registro getRegistro() { return registro; }

    private static void exigir(boolean condicion, String mensaje) {
        if (!condicion) {
            throw new IllegalStateException(mensaje);
        }
    }
}