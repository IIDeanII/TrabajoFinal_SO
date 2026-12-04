package sistemaimpresion.estadisticas;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.util.Locale;
import java.util.OptionalDouble;

import sistemaimpresion.sincronizacion.OperacionesAtomicas;

/**
 * Realiza las mediciones y los cálculos de una simulación.
 * Los contadores no se copian: se consultan en OperacionesAtomicas.
 */
public class Estadisticas {

    private final OperacionesAtomicas operaciones;

    private boolean medicionIniciada;
    private boolean medicionFinalizada;
    private long tiempoInicio;            // nanosegundos (System.nanoTime)
    private long tiempoFinalizacion;      // nanosegundos
    private long tiempoEsperaAcumulado;   // nanosegundos
    private int cantidadEsperas;
    private long tiempoCPU;               // nanosegundos
    private boolean cpuDisponible;
    private int trabajosPendientes;
    private int ocupacionMaxima;

    public Estadisticas(OperacionesAtomicas operaciones) {
        if (operaciones == null) {
            throw new IllegalArgumentException("Las operaciones atómicas no pueden ser null");
        }
        this.operaciones = operaciones;
    }

    public synchronized void iniciarMedicion() {
        tiempoInicio = System.nanoTime();
        medicionIniciada = true;
        medicionFinalizada = false;
    }

    /** Se puede llamar más de una vez: solo cuenta la primera. */
    public synchronized void finalizarMedicion() {
        if (!medicionIniciada) {
            throw new IllegalStateException("La medición no se ha iniciado");
        }
        if (!medicionFinalizada) {
            tiempoFinalizacion = System.nanoTime();
            medicionFinalizada = true;
        }
    }

    public synchronized Duration obtenerTiempoTotal() {
        if (!medicionFinalizada) {
            throw new IllegalStateException("La medición todavía no terminó");
        }
        return Duration.ofNanos(tiempoFinalizacion - tiempoInicio);
    }

    /** Tiempo desde el ingreso a la cola hasta el inicio de impresión de un trabajo. */
    public synchronized void registrarTiempoEspera(Duration espera) {
        if (espera == null) {
            throw new IllegalArgumentException("La espera no puede ser null");
        }
        // Si el reloj del sistema retrocedió, la duración puede salir negativa: se toma como cero
        tiempoEsperaAcumulado += Math.max(0, espera.toNanos());
        cantidadEsperas++;
    }

    /** En milisegundos; vacío si ningún trabajo llegó a iniciar su impresión. */
    public synchronized OptionalDouble obtenerTiempoEsperaPromedio() {
        if (cantidadEsperas == 0) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(tiempoEsperaAcumulado / (double) cantidadEsperas / 1_000_000.0);
    }

    /**
     * Cada hilo lo llama al terminar: suma el tiempo de CPU del hilo que lo invoca.
     * Si la JVM o el sistema no lo permiten, no se registra nada.
     */
    public synchronized void registrarTiempoCPU() {
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        if (!mx.isCurrentThreadCpuTimeSupported()) {
            return;
        }
        long tiempo = mx.getCurrentThreadCpuTime();
        if (tiempo >= 0) {
            tiempoCPU += tiempo;
            cpuDisponible = true;
        }
    }

    /** En milisegundos; vacío si no está disponible. */
    public synchronized OptionalDouble obtenerTiempoCPU() {
        if (!cpuDisponible) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(tiempoCPU / 1_000_000.0);
    }

    /**
     * SimulacionImpresion lo llama al terminar: los pendientes se miden directamente
     * (lo que quedó en la cola más el trabajo en impresión) y no se deducen de los contadores.
     */
    public synchronized void registrarEstadoFinalCola(int trabajosPendientes, int ocupacionMaxima) {
        if (trabajosPendientes < 0 || ocupacionMaxima < 0) {
            throw new IllegalArgumentException("Los valores no pueden ser negativos");
        }
        this.trabajosPendientes = trabajosPendientes;
        this.ocupacionMaxima = ocupacionMaxima;
    }

    public synchronized int getTrabajosPendientes() { return trabajosPendientes; }

    public synchronized int getOcupacionMaxima() { return ocupacionMaxima; }

    /** Trabajos completados / trabajos aceptados x 100; vacío si no hay trabajos aceptados. */
    public synchronized OptionalDouble calcularPorcentajeCompletado() {
        int aceptados = operaciones.getTrabajosAceptados();
        if (aceptados == 0) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(operaciones.getTrabajosCompletados() * 100.0 / aceptados);
    }

    /** Trabajos completados por segundo; vacío si el tiempo total es cero. */
    public synchronized OptionalDouble calcularRendimiento() {
        double segundos = obtenerTiempoTotal().toNanos() / 1_000_000_000.0;
        if (segundos <= 0) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(operaciones.getTrabajosCompletados() / segundos);
    }

    /**
     * Documentos generados que no quedaron en ningún destino: ni duplicados,
     * ni completados, ni fallidos, ni pendientes. En una prueba correcta vale cero.
     */
    public synchronized int calcularTrabajosPerdidos() {
        return operaciones.getDocumentosGenerados() - operaciones.getSolicitudesDuplicadas()
                - (operaciones.getTrabajosCompletados() + operaciones.getTrabajosFallidos()
                + trabajosPendientes);
    }

    /**
     * Arma un ResultadoPrueba con todas las mediciones. La evaluación de los criterios
     * (pruebaCorrecta y error) la completa después GestorPruebas.
     */
    public synchronized ResultadoPrueba obtenerResultados(String idPrueba, String idSimulacion,
                                                          String mecanismo, int repeticion, int usuarios) {
        ResultadoPrueba r = new ResultadoPrueba(idPrueba, idSimulacion, mecanismo, repeticion, usuarios);
        r.setTrabajosGenerados(operaciones.getDocumentosGenerados());
        r.setTrabajosRecibidos(operaciones.getSolicitudesRecibidas());
        r.setSolicitudesDuplicadas(operaciones.getSolicitudesDuplicadas());
        r.setTrabajosAceptados(operaciones.getTrabajosAceptados());
        r.setTrabajosCompletados(operaciones.getTrabajosCompletados());
        r.setTrabajosFallidos(operaciones.getTrabajosFallidos());
        r.setTrabajosPendientes(trabajosPendientes);
        r.setTrabajosPerdidos(calcularTrabajosPerdidos());
        r.setPaginasImpresas(operaciones.getPaginasImpresas());
        r.setOcupacionMaxima(ocupacionMaxima);
        r.setPorcentajeCompletado(valorONulo(calcularPorcentajeCompletado()));
        r.setTiempoTotal(obtenerTiempoTotal().toNanos() / 1_000_000_000.0);
        r.setEsperaPromedio(valorONulo(obtenerTiempoEsperaPromedio()));
        r.setTiempoCPU(valorONulo(obtenerTiempoCPU()));
        r.setRendimiento(valorONulo(calcularRendimiento()));
        return r;
    }

    /** Muestra el resumen en consola. Se llama después de finalizarMedicion(). */
    public synchronized void mostrarResumen() {
        double segundos = obtenerTiempoTotal().toNanos() / 1_000_000_000.0;
        System.out.println(String.join("\n",
                "--- Resumen de la simulación ---",
                "Documentos generados: " + operaciones.getDocumentosGenerados(),
                "Solicitudes enviadas: " + operaciones.getSolicitudesEnviadas(),
                "Solicitudes recibidas: " + operaciones.getSolicitudesRecibidas(),
                "Solicitudes duplicadas: " + operaciones.getSolicitudesDuplicadas(),
                "Trabajos aceptados: " + operaciones.getTrabajosAceptados(),
                "Trabajos completados: " + operaciones.getTrabajosCompletados(),
                "Trabajos fallidos: " + operaciones.getTrabajosFallidos(),
                "Trabajos pendientes: " + trabajosPendientes,
                "Trabajos perdidos: " + calcularTrabajosPerdidos(),
                "Páginas impresas: " + operaciones.getPaginasImpresas(),
                "Capacidad máxima alcanzada: " + ocupacionMaxima,
                String.format(Locale.US, "Tiempo total: %.2f s", segundos),
                "Tiempo de espera promedio: "
                        + formatear(obtenerTiempoEsperaPromedio(), "ms", "No aplicable"),
                "Rendimiento: " + formatear(calcularRendimiento(), "trabajos/s", "No aplicable"),
                "Porcentaje completado: " + formatear(calcularPorcentajeCompletado(), "%", "No aplicable"),
                "Tiempo de CPU: " + formatear(obtenerTiempoCPU(), "ms", "No disponible")));
    }

    private static Double valorONulo(OptionalDouble valor) {
        return valor.isPresent() ? valor.getAsDouble() : null;
    }

    private static String formatear(OptionalDouble valor, String unidad, String sinDato) {
        if (!valor.isPresent()) {
            return sinDato;
        }
        return String.format(Locale.US, "%.2f %s", valor.getAsDouble(), unidad);
    }
}