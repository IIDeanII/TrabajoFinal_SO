package sistemaimpresion.sistema;

import java.time.Duration;

import sistemaimpresion.estadisticas.Estadisticas;
import sistemaimpresion.estadisticas.Registro;
import sistemaimpresion.modelo.EstadoImpresora;
import sistemaimpresion.modelo.EstadoTrabajo;
import sistemaimpresion.modelo.TrabajoImpresion;
import sistemaimpresion.sincronizacion.ColaImpresion;
import sistemaimpresion.sincronizacion.OperacionesAtomicas;

/**
 * Único consumidor de la cola. Procesa los trabajos en orden FIFO y comunica
 * eventos y mediciones; no calcula estadísticas ni escribe archivos.
 */
public class Impresora implements Runnable {

    private final String idImpresora;
    private final String nombre;
    private volatile EstadoImpresora estado;
    private final long tiempoPorPagina; // milisegundos
    private final ColaImpresion colaImpresion;
    private final Estadisticas estadisticas;
    private final Registro registro;
    private final OperacionesAtomicas operaciones;

    private volatile TrabajoImpresion trabajoActual;
    private volatile boolean interrumpida;
    private volatile boolean falloInesperado;

    public Impresora(String idImpresora, String nombre, long tiempoPorPagina,
                     ColaImpresion colaImpresion, Estadisticas estadisticas,
                     Registro registro, OperacionesAtomicas operaciones) {
        if (colaImpresion == null || estadisticas == null || registro == null || operaciones == null) {
            throw new IllegalArgumentException("La cola, las estadísticas, el registro y las operaciones son obligatorios");
        }
        this.idImpresora = idImpresora;
        this.nombre = nombre;
        this.tiempoPorPagina = tiempoPorPagina;
        this.colaImpresion = colaImpresion;
        this.estadisticas = estadisticas;
        this.registro = registro;
        this.operaciones = operaciones;
        this.estado = EstadoImpresora.DISPONIBLE;
    }

    public void ejecutar() {
        try {
            TrabajoImpresion trabajo;
            while ((trabajo = esperarTrabajo()) != null) {
                procesarTrabajo(trabajo);
            }
        } catch (RuntimeException e) {
            // Error inesperado: la impresora ya no puede imprimir. Se marcan como fallidos
            // los trabajos que queden hasta que la cola cierre, para no bloquear al servidor.
            falloInesperado = true;
            registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                    "Error inesperado en la impresora: " + e);
            TrabajoImpresion actual = trabajoActual;
            if (actual != null && (actual.getEstado() == EstadoTrabajo.PENDIENTE
                    || actual.getEstado() == EstadoTrabajo.EN_IMPRESION)) {
                fallarTrabajo(actual, "Error inesperado de la impresora");
            }
            descartarPendientes("La impresora dejó de funcionar");
        } finally {
            actualizarEstado(EstadoImpresora.FINALIZADO);
            estadisticas.registrarTiempoCPU();
            if (interrumpida) {
                Thread.currentThread().interrupt(); // se restaura la bandera al terminar
            }
        }
    }

    @Override
    public void run() {
        ejecutar();
    }

    /** Espera el siguiente trabajo. Una interrupción se registra y se sigue vaciando la cola. */
    private TrabajoImpresion esperarTrabajo() {
        while (true) {
            actualizarEstado(EstadoImpresora.ESPERANDO);
            try {
                return colaImpresion.obtenerSiguienteTrabajo();
            } catch (InterruptedException e) {
                interrumpida = true;
                registro.registrarOperacion(Registro.INTERRUPCION, null, null,
                        "Impresora interrumpida mientras esperaba un trabajo");
            }
        }
    }

    private void procesarTrabajo(TrabajoImpresion trabajo) {
        trabajoActual = trabajo;
        actualizarEstado(EstadoImpresora.IMPRIMIENDO);
        trabajo.iniciarImpresion();
        estadisticas.registrarTiempoEspera(
                Duration.between(trabajo.getHoraIngresoCola(), trabajo.getHoraInicioImpresion()));
        registro.registrarOperacion(Registro.IMPRESION_INICIADA, trabajo.getIdTrabajo(),
                trabajo.getIdUsuario(), "Inicia la impresión de " + trabajo.getNumeroPaginas() + " páginas");
        try {
            simularImpresion(trabajo);
            trabajo.completarImpresion();
            operaciones.incrementarTrabajosCompletados();
            operaciones.incrementarPaginasImpresas(trabajo.getNumeroPaginas());
            registro.registrarOperacion(Registro.IMPRESION_COMPLETADA, trabajo.getIdTrabajo(),
                    trabajo.getIdUsuario(), "Impresión completada");
        } catch (InterruptedException e) {
            // Se consume la interrupción: el documento falla y la impresora sigue con los pendientes
            interrumpida = true;
            registro.registrarOperacion(Registro.INTERRUPCION, trabajo.getIdTrabajo(),
                    trabajo.getIdUsuario(), "Impresora interrumpida durante la impresión");
            fallarTrabajo(trabajo, "Impresión interrumpida después de "
                    + trabajo.getPaginasProcesadas() + " de " + trabajo.getNumeroPaginas() + " páginas");
        }
        trabajoActual = null;
    }

    /** Imprime página por página; cada página tarda tiempoPorPagina milisegundos. */
    private void simularImpresion(TrabajoImpresion trabajo) throws InterruptedException {
        for (int pagina = 1; pagina <= trabajo.getNumeroPaginas(); pagina++) {
            Thread.sleep(tiempoPorPagina);
            trabajo.registrarPaginaProcesada();
        }
    }

    private void fallarTrabajo(TrabajoImpresion trabajo, String motivo) {
        trabajo.marcarFallido(motivo);
        operaciones.incrementarTrabajosFallidos();
        registro.registrarOperacion(Registro.TRABAJO_FALLIDO, trabajo.getIdTrabajo(),
                trabajo.getIdUsuario(), motivo + " (páginas procesadas: " + trabajo.getPaginasProcesadas() + ")");
    }

    /** Retira los trabajos que lleguen hasta que la cola esté cerrada y vacía, marcándolos como fallidos. */
    private void descartarPendientes(String motivo) {
        while (true) {
            try {
                TrabajoImpresion trabajo = colaImpresion.obtenerSiguienteTrabajo();
                if (trabajo == null) {
                    return;
                }
                fallarTrabajo(trabajo, motivo);
            } catch (InterruptedException e) {
                interrumpida = true;
            }
        }
    }

    private void actualizarEstado(EstadoImpresora nuevoEstado) {
        this.estado = nuevoEstado;
    }

    public EstadoImpresora getEstado() { return estado; }

    public String getIdImpresora() { return idImpresora; }

    public String getNombre() { return nombre; }

    /** true si hubo una interrupción o un error inesperado: la prueba debe marcarse como fallida. */
    public boolean huboFallo() { return interrumpida || falloInesperado; }
}