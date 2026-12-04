package sistemaimpresion.sincronizacion;

import java.util.concurrent.LinkedBlockingQueue;

import sistemaimpresion.modelo.SolicitudImpresion;

/**
 * Canal de comunicación entre los usuarios (que envían) y el servidor
 * (que recibe). Usa una LinkedBlockingQueue sin capacidad explícita,
 * así los usuarios nunca se bloquean al enviar.
 */
public class MensajesImpresion {

    private final LinkedBlockingQueue<MensajeImpresion> canal = new LinkedBlockingQueue<>();

    /** Envía una solicitud. Como el canal no tiene límite, nunca bloquea. */
    public void enviarSolicitud(SolicitudImpresion solicitud) {
        if (solicitud == null) {
            throw new IllegalArgumentException("La solicitud no puede ser null");
        }
        canal.offer(new MensajeImpresion(TipoMensaje.SOLICITUD, solicitud));
    }

    /** Lo envía el hilo principal cuando todos los usuarios terminaron. */
    public void enviarFinUsuarios() {
        canal.offer(new MensajeImpresion(TipoMensaje.FIN_USUARIOS, null));
    }

    /** Espera hasta que haya un mensaje. Respeta las interrupciones. */
    public MensajeImpresion recibirMensaje() throws InterruptedException {
        return canal.take();
    }
}