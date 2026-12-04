package sistemaimpresion.sistema;

import java.util.Random;

import sistemaimpresion.modelo.SolicitudImpresion;
import sistemaimpresion.sincronizacion.MensajesImpresion;
import sistemaimpresion.sincronizacion.OperacionesAtomicas;

/**
 * Usuario que genera documentos ficticios y envía sus solicitudes por el canal.
 * No accede directamente a la cola. Cada usuario tiene su propio generador
 * aleatorio con una semilla derivada, así sus datos son los mismos en cada ejecución.
 */
public class Usuario implements Runnable {

    private final String idUsuario;
    private final String nombre;
    private final int cantidadDocumentos;
    private final MensajesImpresion canalEntrada;
    private final ConfiguracionSimulacion configuracion;
    private final OperacionesAtomicas operaciones;
    private final Random aleatorio;
    private int documentosCreados; // solo lo usa el hilo de este usuario

    public Usuario(int numeroUsuario, int cantidadDocumentos, MensajesImpresion canalEntrada,
                   ConfiguracionSimulacion configuracion, OperacionesAtomicas operaciones) {
        if (canalEntrada == null || configuracion == null || operaciones == null) {
            throw new IllegalArgumentException("El canal, la configuración y las operaciones son obligatorios");
        }
        this.idUsuario = "U" + numeroUsuario;
        this.nombre = "Usuario " + numeroUsuario;
        this.cantidadDocumentos = cantidadDocumentos;
        this.canalEntrada = canalEntrada;
        this.configuracion = configuracion;
        this.operaciones = operaciones;
        // Semilla base + número de usuario mezclado con una constante grande,
        // para que usuarios consecutivos no tengan secuencias parecidas
        this.aleatorio = new Random(configuracion.getSemillaAleatoria()
                + numeroUsuario * 0x9E3779B97F4A7C15L);
    }

    /** Crea el siguiente documento ficticio con un número de páginas aleatorio. */
    public SolicitudImpresion generarDocumento() {
        documentosCreados++;
        int minimo = configuracion.getMinPaginas();
        int maximo = configuracion.getMaxPaginas();
        int paginas = minimo + aleatorio.nextInt(maximo - minimo + 1);
        String idSolicitud = idUsuario + "-D" + documentosCreados;
        String nombreDocumento = "Documento_" + idUsuario + "_" + documentosCreados;
        operaciones.incrementarDocumentosGenerados();
        return new SolicitudImpresion(idSolicitud, idUsuario, nombreDocumento, paginas);
    }

    public void enviarSolicitud(SolicitudImpresion solicitud) {
        canalEntrada.enviarSolicitud(solicitud);
        operaciones.incrementarSolicitudesEnviadas();
    }

    /** Intervalo aleatorio en milisegundos dentro del rango configurado. */
    private long siguienteIntervalo() {
        long minimo = configuracion.getIntervaloMinimo();
        long maximo = configuracion.getIntervaloMaximo();
        return aleatorio.nextLong(minimo, maximo + 1);
    }

    public void ejecutar() {
        try {
            for (int i = 1; i <= cantidadDocumentos && !Thread.currentThread().isInterrupted(); i++) {
                SolicitudImpresion solicitud = generarDocumento();
                long intervalo = siguienteIntervalo();
                enviarSolicitud(solicitud);
                if (i < cantidadDocumentos && intervalo > 0) {
                    Thread.sleep(intervalo);
                }
            }
        } catch (InterruptedException e) {
            // Se detiene la generación de nuevas solicitudes
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void run() {
        ejecutar();
    }

    public String getIdUsuario() { return idUsuario; }

    public String getNombre() { return nombre; }
}