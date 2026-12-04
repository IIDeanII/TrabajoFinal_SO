package sistemaimpresion.estadisticas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Registra los eventos principales de una simulación en el orden en que ocurren
 * y guarda los archivos TXT y CSV. Acumula los eventos en memoria y escribe
 * los archivos al finalizar. No registra cada intento de acceso ni cada espera.
 */
public class Registro {

    // Tipos de evento (solo para evitar errores de escritura en otras clases)
    public static final String SIMULACION_INICIADA = "SIMULACION_INICIADA";
    public static final String SIMULACION_FINALIZADA = "SIMULACION_FINALIZADA";
    public static final String SOLICITUD_ENVIADA = "SOLICITUD_ENVIADA";
    public static final String SOLICITUD_RECIBIDA = "SOLICITUD_RECIBIDA";
    public static final String SOLICITUD_DUPLICADA = "SOLICITUD_DUPLICADA";
    public static final String SOLICITUD_INVALIDA = "SOLICITUD_INVALIDA";
    public static final String TRABAJO_ACEPTADO = "TRABAJO_ACEPTADO";
    public static final String IMPRESION_INICIADA = "IMPRESION_INICIADA";
    public static final String IMPRESION_COMPLETADA = "IMPRESION_COMPLETADA";
    public static final String TRABAJO_FALLIDO = "TRABAJO_FALLIDO";
    public static final String COLA_CERRADA = "COLA_CERRADA";
    public static final String INTERRUPCION = "INTERRUPCION";

    public static final Path RAIZ_PREDETERMINADA = Path.of("registros");

    private static final String CARPETA_SIMULACIONES = "simulaciones";
    private static final String ARCHIVO_OPERACIONES = "registro_operaciones.txt";
    private static final String ARCHIVO_RESULTADOS = "resultados_pruebas.csv";
    private static final String ARCHIVO_RESUMEN = "resumen_comparativo.csv";
    private static final DateTimeFormatter FORMATO_FECHA =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private static final String[] ENCABEZADOS_RESULTADOS = {
        "ID prueba", "ID simulación", "Mecanismo", "Repetición", "Usuarios",
        "Trabajos generados", "Trabajos recibidos", "Solicitudes duplicadas",
        "Trabajos aceptados", "Trabajos completados", "Trabajos fallidos",
        "Trabajos pendientes", "Trabajos perdidos", "Páginas impresas",
        "Capacidad máxima alcanzada", "Porcentaje completado (%)", "Tiempo total (s)",
        "Espera promedio (ms)", "Tiempo CPU (ms)", "Rendimiento (trabajos/s)",
        "Prueba correcta", "Error"
    };

    /** Evento interno del registro. */
    private record EventoRegistro(long numeroEvento, LocalDateTime fechaHora, String tipoEvento,
                                  String idTrabajo, String idUsuario, String descripcion) { }

    private final Queue<EventoRegistro> eventos = new ConcurrentLinkedQueue<>();
    private long contadorEventos;
    private final String idSimulacion;
    private final Path carpetaRaiz;
    private final Path carpetaSimulacion;

    public Registro(String idSimulacion) {
        this(RAIZ_PREDETERMINADA, idSimulacion);
    }

    public Registro(Path carpetaRaiz, String idSimulacion) {
        if (carpetaRaiz == null || idSimulacion == null || idSimulacion.isBlank()) {
            throw new IllegalArgumentException("La carpeta y el id de simulación son obligatorios");
        }
        this.carpetaRaiz = carpetaRaiz;
        this.idSimulacion = idSimulacion;
        this.carpetaSimulacion = carpetaRaiz.resolve(CARPETA_SIMULACIONES).resolve(idSimulacion);
    }

    /** Devuelve el siguiente id libre (SIM-001, SIM-002...) mirando las carpetas existentes. */
    public static String siguienteIdSimulacion(Path carpetaRaiz) throws IOException {
        Path carpeta = carpetaRaiz.resolve(CARPETA_SIMULACIONES);
        int maximo = 0;
        if (Files.isDirectory(carpeta)) {
            Pattern patron = Pattern.compile("SIM-(\\d{1,6})");
            try (Stream<Path> hijos = Files.list(carpeta)) {
                for (Path hijo : hijos.toList()) {
                    Matcher m = patron.matcher(hijo.getFileName().toString());
                    if (m.matches()) {
                        maximo = Math.max(maximo, Integer.parseInt(m.group(1)));
                    }
                }
            }
        }
        return String.format("SIM-%03d", maximo + 1);
    }

    /**
     * Asigna el número y agrega el evento en un solo paso, para que
     * el orden de la lista coincida con la numeración.
     */
    public synchronized void registrarOperacion(String tipoEvento, String idTrabajo,
                                                String idUsuario, String descripcion) {
        contadorEventos++;
        eventos.add(new EventoRegistro(contadorEventos, LocalDateTime.now(),
                tipoEvento, idTrabajo, idUsuario, descripcion));
    }

    public Path crearCarpetaSimulacion() throws IOException {
        return Files.createDirectories(carpetaSimulacion);
    }

    /**
     * Guarda registro_operaciones.txt y resultados_pruebas.csv en la carpeta
     * de la simulación. También sirve para guardar resultados parciales.
     */
    public void guardarResultados(ResultadoPrueba resultado) throws IOException {
        if (resultado == null) {
            throw new IllegalArgumentException("El resultado no puede ser null");
        }
        crearCarpetaSimulacion();

        List<String> operaciones = new ArrayList<>();
        for (EventoRegistro evento : eventos) {
            operaciones.add(formatearEvento(evento));
        }
        Files.write(carpetaSimulacion.resolve(ARCHIVO_OPERACIONES), operaciones, StandardCharsets.UTF_8);

        List<String> csv = new ArrayList<>();
        csv.add(fila(ENCABEZADOS_RESULTADOS));
        csv.add(fila(aFila(resultado)));
        escribirCsv(carpetaSimulacion.resolve(ARCHIVO_RESULTADOS), csv);
    }

    /** Guarda registros/resumen_comparativo.csv con las filas que le entregue GestorPruebas. */
    public void guardarResumenComparativo(String[] encabezados, List<String[]> filas) throws IOException {
        if (encabezados == null || filas == null) {
            throw new IllegalArgumentException("Los encabezados y las filas son obligatorios");
        }
        Files.createDirectories(carpetaRaiz);
        List<String> csv = new ArrayList<>();
        csv.add(fila(encabezados));
        for (String[] f : filas) {
            csv.add(fila(f));
        }
        escribirCsv(carpetaRaiz.resolve(ARCHIVO_RESUMEN), csv);
    }

    public String getIdSimulacion() { return idSimulacion; }

    public Path getCarpetaSimulacion() { return carpetaSimulacion; }

    private static String formatearEvento(EventoRegistro e) {
        return String.format("#%04d | %s | %-22s | trabajo=%s | usuario=%s | %s",
                e.numeroEvento(), FORMATO_FECHA.format(e.fechaHora()), e.tipoEvento(),
                valor(e.idTrabajo()), valor(e.idUsuario()), e.descripcion());
    }

    private static String valor(String texto) {
        return (texto == null || texto.isBlank()) ? "-" : texto;
    }

    private static String[] aFila(ResultadoPrueba r) {
        return new String[] {
            r.getIdPrueba(),
            r.getIdSimulacion(),
            r.getMecanismo(),
            String.valueOf(r.getRepeticion()),
            String.valueOf(r.getUsuarios()),
            String.valueOf(r.getTrabajosGenerados()),
            String.valueOf(r.getTrabajosRecibidos()),
            String.valueOf(r.getSolicitudesDuplicadas()),
            String.valueOf(r.getTrabajosAceptados()),
            String.valueOf(r.getTrabajosCompletados()),
            String.valueOf(r.getTrabajosFallidos()),
            String.valueOf(r.getTrabajosPendientes()),
            String.valueOf(r.getTrabajosPerdidos()),
            String.valueOf(r.getPaginasImpresas()),
            String.valueOf(r.getOcupacionMaxima()),
            decimal(r.getPorcentajeCompletado(), "No aplicable"),
            String.format(Locale.US, "%.2f", r.getTiempoTotal()),
            decimal(r.getEsperaPromedio(), "No aplicable"),
            decimal(r.getTiempoCPU(), "No disponible"),
            decimal(r.getRendimiento(), "No aplicable"),
            r.isPruebaCorrecta() ? "Sí" : "No",
            r.getError()
        };
    }

    private static String decimal(Double valor, String sinDato) {
        return valor == null ? sinDato : String.format(Locale.US, "%.2f", valor);
    }

    /** Une las celdas con comas, poniendo comillas cuando el texto lo necesita. */
    private static String fila(String... celdas) {
        return Arrays.stream(celdas).map(Registro::celda).collect(Collectors.joining(","));
    }

    private static String celda(String texto) {
        if (texto == null) {
            return "";
        }
        if (texto.contains(",") || texto.contains("\"") || texto.contains("\n") || texto.contains("\r")) {
            return "\"" + texto.replace("\"", "\"\"") + "\"";
        }
        return texto;
    }

    /** Escribe el CSV en UTF-8 con BOM, para que Excel muestre bien las tildes. */
    private static void escribirCsv(Path archivo, List<String> lineas) throws IOException {
        lineas.set(0, "\uFEFF" + lineas.get(0));
        Files.write(archivo, lineas, StandardCharsets.UTF_8);
    }
}