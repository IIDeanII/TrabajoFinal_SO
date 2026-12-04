package sistemaimpresion.sistema;

import java.util.ArrayList;
import java.util.List;

/**
 * Parámetros de una simulación. Se puede modificar solo cuando
 * no hay hilos en ejecución (mientras no esté bloqueada).
 */
public class ConfiguracionSimulacion {

    // Valores predeterminados
    public static final int USUARIOS_PREDETERMINADO = 5;
    public static final int DOCUMENTOS_POR_USUARIO_PREDETERMINADO = 3;
    public static final int CAPACIDAD_COLA_PREDETERMINADA = 5;
    public static final int MIN_PAGINAS_PREDETERMINADO = 1;
    public static final int MAX_PAGINAS_PREDETERMINADO = 5;
    public static final long TIEMPO_POR_PAGINA_PREDETERMINADO = 500;
    public static final int REPETICIONES_PREDETERMINADAS = 3;
    public static final long INTERVALO_MINIMO_PREDETERMINADO = 0;
    public static final long INTERVALO_MAXIMO_PREDETERMINADO = 1000;

    // Límites y valores fijos
    public static final int CANTIDAD_IMPRESORAS = 1;
    public static final int PAGINAS_MINIMAS_PERMITIDAS = 1;
    public static final int PAGINAS_MAXIMAS_PERMITIDAS = 20;
    public static final long SEMILLA_FIJA = 12345L;

    private int cantidadUsuarios;
    private int documentosPorUsuario;
    private int capacidadCola;
    private int minPaginas;
    private int maxPaginas;
    private long tiempoPorPagina;      // en milisegundos
    private int cantidadRepeticiones;
    private long intervaloMinimo;      // en milisegundos
    private long intervaloMaximo;      // en milisegundos
    private final long semillaAleatoria = SEMILLA_FIJA;

    private volatile boolean bloqueada;

    public ConfiguracionSimulacion() {
        asignarValoresPredeterminados();
    }

    /** Devuelve la lista de errores de la configuración actual (vacía si es válida). */
    public List<String> validarConfiguracion() {
        List<String> errores = new ArrayList<>();
        if (cantidadUsuarios < 1) {
            errores.add("La cantidad de usuarios debe ser mayor o igual a 1.");
        }
        if (documentosPorUsuario < 1) {
            errores.add("Los documentos por usuario deben ser mayores o iguales a 1.");
        }
        if (capacidadCola < 1) {
            errores.add("La capacidad de la cola debe ser mayor o igual a 1.");
        }
        if (minPaginas < PAGINAS_MINIMAS_PERMITIDAS || minPaginas > PAGINAS_MAXIMAS_PERMITIDAS) {
            errores.add("Las páginas mínimas deben estar entre "
                    + PAGINAS_MINIMAS_PERMITIDAS + " y " + PAGINAS_MAXIMAS_PERMITIDAS + ".");
        }
        if (maxPaginas < PAGINAS_MINIMAS_PERMITIDAS || maxPaginas > PAGINAS_MAXIMAS_PERMITIDAS) {
            errores.add("Las páginas máximas deben estar entre "
                    + PAGINAS_MINIMAS_PERMITIDAS + " y " + PAGINAS_MAXIMAS_PERMITIDAS + ".");
        }
        if (maxPaginas < minPaginas) {
            errores.add("Las páginas máximas no pueden ser menores que las mínimas.");
        }
        if (tiempoPorPagina <= 0) {
            errores.add("El tiempo por página debe ser mayor que cero.");
        }
        if (cantidadRepeticiones < 1) {
            errores.add("Las repeticiones deben ser mayores o iguales a 1.");
        }
        if (intervaloMinimo < 0 || intervaloMaximo < 0) {
            errores.add("Los intervalos no pueden ser negativos.");
        }
        if (intervaloMaximo < intervaloMinimo) {
            errores.add("El intervalo máximo no puede ser menor que el mínimo.");
        }
        return errores;
    }

    public synchronized void restablecerValoresPredeterminados() {
        verificarNoBloqueada();
        asignarValoresPredeterminados();
    }

    /**
     * Cambia todos los parámetros a la vez. Si algún valor no es válido,
     * lanza IllegalArgumentException y la configuración queda como estaba.
     */
    public synchronized void actualizarConfiguracion(int cantidadUsuarios, int documentosPorUsuario,
                                                     int capacidadCola, int minPaginas, int maxPaginas,
                                                     long tiempoPorPagina, int cantidadRepeticiones,
                                                     long intervaloMinimo, long intervaloMaximo) {
        verificarNoBloqueada();

        ConfiguracionSimulacion candidata = new ConfiguracionSimulacion();
        candidata.asignar(cantidadUsuarios, documentosPorUsuario, capacidadCola, minPaginas,
                maxPaginas, tiempoPorPagina, cantidadRepeticiones, intervaloMinimo, intervaloMaximo);

        List<String> errores = candidata.validarConfiguracion();
        if (!errores.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errores));
        }
        asignar(cantidadUsuarios, documentosPorUsuario, capacidadCola, minPaginas,
                maxPaginas, tiempoPorPagina, cantidadRepeticiones, intervaloMinimo, intervaloMaximo);
    }

    /** Texto con la configuración actual, para mostrarla al administrador. */
    public String obtenerConfiguracion() {
        return String.join("\n",
                "Usuarios concurrentes: " + cantidadUsuarios,
                "Documentos por usuario: " + documentosPorUsuario,
                "Total de documentos: " + getTotalDocumentos(),
                "Capacidad de la cola: " + capacidadCola + " trabajos pendientes",
                "Cantidad de impresoras: " + CANTIDAD_IMPRESORAS,
                "Páginas por documento: " + minPaginas + " a " + maxPaginas,
                "Tiempo por página: " + tiempoPorPagina + " ms",
                "Repeticiones por mecanismo: " + cantidadRepeticiones,
                "Intervalo entre solicitudes: " + intervaloMinimo + " a " + intervaloMaximo + " ms",
                "Semilla aleatoria: " + semillaAleatoria);
    }

    /** SistemaImpresion lo llama al iniciar los hilos. */
    public synchronized void bloquear() {
        bloqueada = true;
    }

    /** SistemaImpresion lo llama cuando todos los hilos terminaron. */
    public synchronized void desbloquear() {
        bloqueada = false;
    }

    public boolean estaBloqueada() { return bloqueada; }

    public int getCantidadUsuarios() { return cantidadUsuarios; }
    public int getDocumentosPorUsuario() { return documentosPorUsuario; }
    public int getTotalDocumentos() { return cantidadUsuarios * documentosPorUsuario; }
    public int getCapacidadCola() { return capacidadCola; }
    public int getMinPaginas() { return minPaginas; }
    public int getMaxPaginas() { return maxPaginas; }
    public long getTiempoPorPagina() { return tiempoPorPagina; }
    public int getCantidadRepeticiones() { return cantidadRepeticiones; }
    public long getIntervaloMinimo() { return intervaloMinimo; }
    public long getIntervaloMaximo() { return intervaloMaximo; }
    public long getSemillaAleatoria() { return semillaAleatoria; }

    private void verificarNoBloqueada() {
        if (bloqueada) {
            throw new IllegalStateException(
                    "No se puede modificar la configuración mientras la simulación está en ejecución.");
        }
    }

    private void asignarValoresPredeterminados() {
        asignar(USUARIOS_PREDETERMINADO, DOCUMENTOS_POR_USUARIO_PREDETERMINADO,
                CAPACIDAD_COLA_PREDETERMINADA, MIN_PAGINAS_PREDETERMINADO, MAX_PAGINAS_PREDETERMINADO,
                TIEMPO_POR_PAGINA_PREDETERMINADO, REPETICIONES_PREDETERMINADAS,
                INTERVALO_MINIMO_PREDETERMINADO, INTERVALO_MAXIMO_PREDETERMINADO);
    }

    private void asignar(int cantidadUsuarios, int documentosPorUsuario, int capacidadCola,
                         int minPaginas, int maxPaginas, long tiempoPorPagina,
                         int cantidadRepeticiones, long intervaloMinimo, long intervaloMaximo) {
        this.cantidadUsuarios = cantidadUsuarios;
        this.documentosPorUsuario = documentosPorUsuario;
        this.capacidadCola = capacidadCola;
        this.minPaginas = minPaginas;
        this.maxPaginas = maxPaginas;
        this.tiempoPorPagina = tiempoPorPagina;
        this.cantidadRepeticiones = cantidadRepeticiones;
        this.intervaloMinimo = intervaloMinimo;
        this.intervaloMaximo = intervaloMaximo;
    }
}