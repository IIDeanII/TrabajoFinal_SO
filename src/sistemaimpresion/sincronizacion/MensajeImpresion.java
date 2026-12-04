package sistemaimpresion.sincronizacion;

import sistemaimpresion.modelo.SolicitudImpresion;

/**
 * Mensaje tipado del canal. Si el tipo es FIN_USUARIOS, la solicitud es null.
 * Es inmutable, así que puede pasar entre hilos sin problemas.
 */
public final class MensajeImpresion {

    private final TipoMensaje tipo;
    private final SolicitudImpresion solicitud;

    public MensajeImpresion(TipoMensaje tipo, SolicitudImpresion solicitud) {
        if (tipo == null) {
            throw new IllegalArgumentException("El tipo de mensaje no puede ser null");
        }
        if (tipo == TipoMensaje.SOLICITUD && solicitud == null) {
            throw new IllegalArgumentException("Un mensaje SOLICITUD necesita una solicitud");
        }
        if (tipo == TipoMensaje.FIN_USUARIOS && solicitud != null) {
            throw new IllegalArgumentException("Un mensaje FIN_USUARIOS no lleva solicitud");
        }
        this.tipo = tipo;
        this.solicitud = solicitud;
    }

    public TipoMensaje getTipo() { return tipo; }
    public SolicitudImpresion getSolicitud() { return solicitud; }
}