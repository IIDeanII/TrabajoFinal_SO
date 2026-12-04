package sistemaimpresion.modelo;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Trabajo de impresión que viaja por la cola. Lo crea el servidor a partir
 * de una solicitud válida y lo procesa la impresora. Sus cambios de estado
 * son seguros entre hilos.
 */
public class TrabajoImpresion {

    // Datos que no cambian
    private final String idTrabajo;
    private final String nombreDocumento;
    private final int numeroPaginas;
    private final String idUsuario;
    private final LocalDateTime horaSolicitud;

    // Datos que cambian durante el procesamiento
    private volatile EstadoTrabajo estado;
    private volatile LocalDateTime horaIngresoCola;
    private volatile LocalDateTime horaInicioImpresion;
    private volatile LocalDateTime horaFinalizacion;
    private volatile int paginasProcesadas;
    private volatile String motivoFallo;

    /** El idTrabajo es igual al idSolicitud. */
    public TrabajoImpresion(SolicitudImpresion solicitud) {
        if (solicitud == null) {
            throw new IllegalArgumentException("La solicitud no puede ser null");
        }
        this.idTrabajo = solicitud.getIdSolicitud();
        this.nombreDocumento = solicitud.getNombreDocumento();
        this.numeroPaginas = solicitud.getNumeroPaginas();
        this.idUsuario = solicitud.getIdUsuario();
        this.horaSolicitud = solicitud.getHoraSolicitud();
        this.estado = EstadoTrabajo.PENDIENTE;
        this.paginasProcesadas = 0;
    }

    /** La cola lo llama dentro de su sección crítica, justo al insertar. */
    public synchronized void registrarIngresoCola() {
        if (estado != EstadoTrabajo.PENDIENTE || horaIngresoCola != null) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " ya ingresó a la cola o no está pendiente");
        }
        horaIngresoCola = LocalDateTime.now();
    }

    /** PENDIENTE -> EN_IMPRESION. */
    public synchronized void iniciarImpresion() {
        if (estado != EstadoTrabajo.PENDIENTE) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " no está pendiente (estado: " + estado + ")");
        }
        estado = EstadoTrabajo.EN_IMPRESION;
        horaInicioImpresion = LocalDateTime.now();
    }

    /** Suma una página impresa. Solo vale mientras el trabajo está en impresión. */
    public synchronized void registrarPaginaProcesada() {
        if (estado != EstadoTrabajo.EN_IMPRESION) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " no está en impresión (estado: " + estado + ")");
        }
        if (paginasProcesadas >= numeroPaginas) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " ya procesó todas sus páginas");
        }
        paginasProcesadas++;
    }

    /** EN_IMPRESION -> COMPLETADO. Exige que ya se hayan procesado todas las páginas. */
    public synchronized void completarImpresion() {
        if (estado != EstadoTrabajo.EN_IMPRESION) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " no está en impresión (estado: " + estado + ")");
        }
        if (paginasProcesadas != numeroPaginas) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " tiene " + paginasProcesadas
                            + " de " + numeroPaginas + " páginas procesadas");
        }
        estado = EstadoTrabajo.COMPLETADO;
        horaFinalizacion = LocalDateTime.now();
    }

    /**
     * PENDIENTE o EN_IMPRESION -> FALLIDO. Conserva paginasProcesadas
     * y guarda el motivo. No se reanuda ni se reimprime.
     */
    public synchronized void marcarFallido(String motivo) {
        if (estado == EstadoTrabajo.COMPLETADO || estado == EstadoTrabajo.FALLIDO) {
            throw new IllegalStateException(
                    "El trabajo " + idTrabajo + " ya terminó (estado: " + estado + ")");
        }
        estado = EstadoTrabajo.FALLIDO;
        motivoFallo = (motivo == null || motivo.isBlank()) ? "Motivo no especificado" : motivo;
        horaFinalizacion = LocalDateTime.now();
    }

    /** Tiempo entre inicio y fin de impresión; vacío si todavía no hay datos. */
    public Optional<Duration> calcularTiempoImpresion() {
        LocalDateTime inicio = horaInicioImpresion;
        LocalDateTime fin = horaFinalizacion;
        if (inicio == null || fin == null) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(inicio, fin));
    }

    public String getIdTrabajo() { return idTrabajo; }
    public String getNombreDocumento() { return nombreDocumento; }
    public int getNumeroPaginas() { return numeroPaginas; }
    public String getIdUsuario() { return idUsuario; }
    public EstadoTrabajo getEstado() { return estado; }
    public LocalDateTime getHoraSolicitud() { return horaSolicitud; }
    public LocalDateTime getHoraIngresoCola() { return horaIngresoCola; }
    public LocalDateTime getHoraInicioImpresion() { return horaInicioImpresion; }
    public LocalDateTime getHoraFinalizacion() { return horaFinalizacion; }
    public int getPaginasProcesadas() { return paginasProcesadas; }
    public String getMotivoFallo() { return motivoFallo; }

    @Override
    public String toString() {
        return "Trabajo[" + idTrabajo + ", usuario=" + idUsuario
                + ", paginas=" + paginasProcesadas + "/" + numeroPaginas
                + ", estado=" + estado + "]";
    }
}