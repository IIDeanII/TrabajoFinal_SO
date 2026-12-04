package sistemaimpresion.modelo;

import java.time.LocalDateTime;

/**
 * Clase de datos que representa lo que un usuario pide imprimir.
 * Es inmutable: una vez creada no cambia, por eso puede viajar
 * entre hilos sin necesidad de bloqueos.
 */
public final class SolicitudImpresion {

    private final String idSolicitud;
    private final String idUsuario;
    private final String nombreDocumento;
    private final int numeroPaginas;
    private final LocalDateTime horaSolicitud;

    public SolicitudImpresion(String idSolicitud, String idUsuario,
                              String nombreDocumento, int numeroPaginas) {
        this.idSolicitud = idSolicitud;
        this.idUsuario = idUsuario;
        this.nombreDocumento = nombreDocumento;
        this.numeroPaginas = numeroPaginas;
        this.horaSolicitud = LocalDateTime.now();
    }

    public String getIdSolicitud() { return idSolicitud; }
    public String getIdUsuario() { return idUsuario; }
    public String getNombreDocumento() { return nombreDocumento; }
    public int getNumeroPaginas() { return numeroPaginas; }
    public LocalDateTime getHoraSolicitud() { return horaSolicitud; }

    @Override
    public String toString() {
        return "Solicitud[" + idSolicitud + ", usuario=" + idUsuario
                + ", documento=" + nombreDocumento
                + ", paginas=" + numeroPaginas + "]";
    }
}