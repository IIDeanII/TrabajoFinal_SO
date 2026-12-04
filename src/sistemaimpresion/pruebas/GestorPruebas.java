package sistemaimpresion.pruebas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.OptionalDouble;
import java.util.function.Function;

import sistemaimpresion.estadisticas.Estadisticas;
import sistemaimpresion.estadisticas.Registro;
import sistemaimpresion.estadisticas.ResultadoPrueba;
import sistemaimpresion.modelo.SolicitudImpresion;
import sistemaimpresion.modelo.TrabajoImpresion;
import sistemaimpresion.sincronizacion.ColaImpresion;
import sistemaimpresion.sincronizacion.ColaMonitor;
import sistemaimpresion.sincronizacion.MensajesImpresion;
import sistemaimpresion.sincronizacion.OperacionesAtomicas;
import sistemaimpresion.sistema.ConfiguracionSimulacion;
import sistemaimpresion.sistema.ServidorImpresion;
import sistemaimpresion.sistema.SistemaImpresion;
import sistemaimpresion.sistema.Usuario;

/**
 * Ejecuta las pruebas, evalúa los criterios CP01-CP07 y compara los resultados.
 * Cada repetición usa una simulación independiente (con sus propias instancias).
 */
public class GestorPruebas {

    public static final String PRUEBA_PASO_MENSAJES = "Paso de mensajes";
    public static final String PRUEBA_OPERACIONES_ATOMICAS = "Operaciones atómicas";

    private final ConfiguracionSimulacion configuracion;
    private final Path carpetaRaiz;

    public GestorPruebas(ConfiguracionSimulacion configuracion) {
        this(configuracion, Registro.RAIZ_PREDETERMINADA);
    }

    public GestorPruebas(ConfiguracionSimulacion configuracion, Path carpetaRaiz) {
        if (configuracion == null || carpetaRaiz == null) {
            throw new IllegalArgumentException("La configuración y la carpeta de registros son obligatorias");
        }
        this.configuracion = configuracion;
        this.carpetaRaiz = carpetaRaiz;
    }

    /** Convierte la opción del menú (1 a 6) en el nombre del mecanismo o prueba. */
    public String seleccionarMecanismo(int opcion) {
        return switch (opcion) {
            case 1 -> SistemaImpresion.MECANISMO_SEMAFOROS;
            case 2 -> SistemaImpresion.MECANISMO_MONITORES;
            case 3 -> SistemaImpresion.MECANISMO_MUTEX;
            case 4 -> SistemaImpresion.MECANISMO_SPINLOCKS;
            case 5 -> PRUEBA_PASO_MENSAJES;
            case 6 -> PRUEBA_OPERACIONES_ATOMICAS;
            default -> throw new IllegalArgumentException("Opción de mecanismo no válida: " + opcion);
        };
    }

    /** Ejecuta varias repeticiones independientes de un mecanismo de cola. */
    public List<ResultadoPrueba> ejecutarRepeticiones(String mecanismo, int repeticiones) {
        List<ResultadoPrueba> resultados = new ArrayList<>();
        for (int i = 1; i <= repeticiones; i++) {
            ResultadoPrueba r = ejecutarSimulacion(mecanismo, i, false, 0, false);
            resultados.add(r);
            System.out.printf(Locale.US, "  [%s] repetición %d/%d -> %s: %s (%.2f s)%n",
                    mecanismo, i, repeticiones, r.getIdSimulacion(),
                    r.isPruebaCorrecta() ? "correcta" : "FALLIDA", r.getTiempoTotal());
        }
        return resultados;
    }

    /**
     * Ejecuta UNA simulación completa, evalúa los criterios y guarda los archivos.
     * Si algo falla, devuelve un resultado parcial marcado como fallido, sin lanzar excepciones.
     */
    public ResultadoPrueba ejecutarSimulacion(String mecanismo, int repeticion, boolean interrumpir,
                                              long retardoInterrupcionMs, boolean mostrarResumen) {
        SistemaImpresion sistema = new SistemaImpresion(configuracion, mecanismo, carpetaRaiz);
        ResultadoPrueba resultado;
        try {
            sistema.configurarSimulacion();
            sistema.inicializarComponentes();
            sistema.iniciarSimulacion();
            if (interrumpir) {
                esperar(retardoInterrupcionMs);
                sistema.interrumpirSimulacion();
            }
            sistema.esperarFinalizacion();
            sistema.finalizarSimulacion();
            if (mostrarResumen) {
                sistema.mostrarResultados();
            }
            resultado = sistema.obtenerResultado("PRB-" + sistema.getIdSimulacion(), repeticion);
            evaluarCriterios(sistema, resultado);
        } catch (IOException | RuntimeException e) {
            configuracion.desbloquear(); // por si la falla ocurrió con la configuración bloqueada
            resultado = resultadoParcial(sistema, mecanismo, repeticion, e);
        }
        guardar(sistema, resultado);
        return resultado;
    }

    private static void esperar(long milisegundos) {
        try {
            Thread.sleep(milisegundos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Conserva lo que se pudo medir antes de la falla. */
    private ResultadoPrueba resultadoParcial(SistemaImpresion sistema, String mecanismo,
                                             int repeticion, Exception causa) {
        String idSimulacion = sistema.getIdSimulacion() != null ? sistema.getIdSimulacion() : "SIN-ID";
        ResultadoPrueba parcial;
        try {
            Estadisticas est = sistema.getEstadisticas();
            est.finalizarMedicion();
            est.registrarEstadoFinalCola(sistema.getColaSeleccionada().cantidadTrabajos(),
                    sistema.getColaSeleccionada().obtenerOcupacionMaxima());
            parcial = est.obtenerResultados("PRB-" + idSimulacion, idSimulacion, mecanismo,
                    repeticion, configuracion.getCantidadUsuarios());
        } catch (RuntimeException e) {
            // La falla ocurrió antes de que hubiera mediciones que conservar
            parcial = new ResultadoPrueba("PRB-" + idSimulacion, idSimulacion, mecanismo,
                    repeticion, configuracion.getCantidadUsuarios());
        }
        parcial.setPruebaCorrecta(false);
        parcial.setError("La prueba falló: " + causa);
        return parcial;
    }

    private void guardar(SistemaImpresion sistema, ResultadoPrueba resultado) {
        if (sistema.getRegistro() == null) {
            return; // la falla ocurrió antes de crear el registro
        }
        try {
            sistema.getRegistro().guardarResultados(resultado);
        } catch (IOException e) {
            resultado.setPruebaCorrecta(false);
            resultado.setError(resultado.getError() + "; no se pudieron guardar los archivos: " + e.getMessage());
        }
    }

    /**
     * Evalúa los criterios CP01-CP07 de una simulación ya finalizada y completa
     * pruebaCorrecta y error en el resultado.
     */
    public void evaluarCriterios(SistemaImpresion sistema, ResultadoPrueba r) {
        OperacionesAtomicas ops = sistema.getOperaciones();
        List<TrabajoImpresion> trabajos = sistema.obtenerTrabajosAceptados();
        List<String> fallos = new ArrayList<>();

        if (sistema.huboFallo()) {
            fallos.add("Simulación interrumpida o con errores en algún hilo");
        }

        // Conteo a partir de los estados reales de los trabajos
        int completados = 0;
        int fallidos = 0;
        int pendientes = 0;
        int paginasCompletadas = 0;
        boolean estadosValidos = true;
        for (TrabajoImpresion t : trabajos) {
            switch (t.getEstado()) {
                case COMPLETADO -> {
                    completados++;
                    paginasCompletadas += t.getNumeroPaginas();
                    if (t.getPaginasProcesadas() != t.getNumeroPaginas()
                            || t.getHoraInicioImpresion() == null
                            || t.getHoraFinalizacion() == null
                            || t.getMotivoFallo() != null) {
                        estadosValidos = false;
                    }
                }
                case FALLIDO -> {
                    fallidos++;
                    if (t.getMotivoFallo() == null || t.getHoraFinalizacion() == null) {
                        estadosValidos = false;
                    }
                }
                case PENDIENTE -> {
                    pendientes++;
                    if (t.getHoraInicioImpresion() != null) {
                        estadosValidos = false;
                    }
                }
                case EN_IMPRESION -> estadosValidos = false; // al terminar no debe quedar nada imprimiéndose
            }
        }

        // CP01: no existen trabajos perdidos
        boolean cp01 = r.getTrabajosPerdidos() == 0;
        if (!cp01) {
            fallos.add("CP01: hay " + r.getTrabajosPerdidos() + " trabajos perdidos");
        }

        // CP02: no existen trabajos duplicados (ni aceptados dos veces ni procesados dos veces)
        boolean cp02 = r.getSolicitudesDuplicadas() == 0
                && r.getTrabajosAceptados() <= r.getTrabajosGenerados()
                && r.getTrabajosCompletados() + r.getTrabajosFallidos() <= r.getTrabajosAceptados();
        if (!cp02) {
            fallos.add("CP02: se detectaron duplicados");
        }

        // CP03: la capacidad máxima de la cola se respeta
        int capacidad = sistema.getConfiguracion().getCapacidadCola();
        boolean cp03 = r.getOcupacionMaxima() <= capacidad;
        if (!cp03) {
            fallos.add("CP03: la cola llegó a " + r.getOcupacionMaxima() + " con capacidad " + capacidad);
        }

        // CP05: los estados de los trabajos se actualizaron correctamente y coinciden con los contadores
        boolean cp05 = estadosValidos
                && completados == r.getTrabajosCompletados()
                && fallidos == r.getTrabajosFallidos()
                && pendientes == r.getTrabajosPendientes();
        if (!cp05) {
            fallos.add("CP05: los estados de los trabajos no coinciden (por estado: " + completados
                    + " completados, " + fallidos + " fallidos, " + pendientes + " pendientes)");
        }

        // CP04: exclusión mutua, comprobada de forma indirecta: una violación produciría
        // pérdidas, duplicados, desbordes de capacidad o estados inconsistentes
        boolean cp04 = cp01 && cp02 && cp03 && cp05;
        if (!cp04) {
            fallos.add("CP04: anomalías compatibles con una falla de exclusión mutua (ver CP01, CP02, CP03 y CP05)");
        }

        // CP06: en un cierre normal se procesan todos los trabajos aceptados
        boolean cierreNormal = !sistema.huboFallo();
        boolean cp06 = !cierreNormal
                || (r.getTrabajosCompletados() == r.getTrabajosAceptados()
                && r.getTrabajosFallidos() == 0 && r.getTrabajosPendientes() == 0);
        if (!cp06) {
            fallos.add("CP06: en un cierre normal no se procesaron todos los trabajos aceptados");
        }

        // CP07: los contadores reflejan correctamente las operaciones
        boolean balance = ops.getTrabajosAceptados()
                == ops.getTrabajosCompletados() + ops.getTrabajosFallidos() + r.getTrabajosPendientes();
        boolean flujo = ops.getDocumentosGenerados() == ops.getSolicitudesEnviadas()
                && ops.getSolicitudesEnviadas() == ops.getSolicitudesRecibidas()
                && ops.getSolicitudesRecibidas() == ops.getTrabajosAceptados() + ops.getSolicitudesDuplicadas();
        boolean paginas = ops.getPaginasImpresas() == paginasCompletadas;
        boolean cp07 = balance && flujo && paginas;
        if (!cp07) {
            fallos.add("CP07: los contadores no son coherentes (balance=" + balance
                    + ", flujo=" + flujo + ", páginas=" + paginas + ")");
        }

        r.setPruebaCorrecta(fallos.isEmpty());
        r.setError(fallos.isEmpty() ? "Ninguno" : String.join("; ", fallos));
    }
	
	    // ===================== PARTE 2 =====================

    private static final String[] ENCABEZADOS_RESUMEN = {
        "Mecanismo", "Repeticiones válidas", "Repeticiones fallidas",
        "Tiempo total promedio (s)", "Espera promedio (ms)",
        "Rendimiento promedio (trabajos/s)", "Tiempo CPU promedio (ms)",
        "Capacidad máxima alcanzada"
    };

    private static final String[] ENCABEZADOS_CONSOLA = {
        "Mecanismo", "Válidas", "Fallidas", "Tiempo (s)", "Espera (ms)",
        "Rend. (tr/s)", "CPU (ms)", "Cola máx."
    };

    /** Resultados de la última tanda: solo los mecanismos de cola entran en la comparación. */
    private final Map<String, List<ResultadoPrueba>> comparativos = new LinkedHashMap<>();
    private final List<ResultadoPrueba> complementarios = new ArrayList<>();

    @FunctionalInterface
    private interface PruebaComplementaria {
        ResultadoPrueba ejecutar(String idSimulacion, Registro registro) throws Exception;
    }

    private void reiniciarResultados() {
        comparativos.clear();
        complementarios.clear();
    }

    /**
     * Modo manual: ejecuta una sola vez el mecanismo elegido (opción 1 a 6 del menú).
     * Solo en los mecanismos de cola se puede pedir una interrupción simulada.
     */
    public ResultadoPrueba ejecutarPruebaManual(int opcionMecanismo, boolean simularInterrupcion,
                                                long retardoInterrupcionMs) {
        String nombre = seleccionarMecanismo(opcionMecanismo);
        reiniciarResultados();
        ResultadoPrueba resultado;
        if (SistemaImpresion.MECANISMOS_COLA.contains(nombre)) {
            resultado = ejecutarSimulacion(nombre, 1, simularInterrupcion, retardoInterrupcionMs, true);
            comparativos.put(nombre, new ArrayList<>(List.of(resultado)));
        } else {
            resultado = nombre.equals(PRUEBA_PASO_MENSAJES)
                    ? ejecutarPruebaPasoMensajes()
                    : ejecutarPruebaOperacionesAtomicas();
            complementarios.add(resultado);
            System.out.printf(Locale.US,
                    "  generados=%d recibidos=%d duplicadas=%d aceptados=%d completados=%d fallidos=%d páginas=%d tiempo=%.2f s%n",
                    resultado.getTrabajosGenerados(), resultado.getTrabajosRecibidos(),
                    resultado.getSolicitudesDuplicadas(), resultado.getTrabajosAceptados(),
                    resultado.getTrabajosCompletados(), resultado.getTrabajosFallidos(),
                    resultado.getPaginasImpresas(), resultado.getTiempoTotal());
        }
        mostrarVeredicto(resultado);
        return resultado;
    }

    private void mostrarVeredicto(ResultadoPrueba r) {
        System.out.println("Veredicto de " + r.getMecanismo() + " (" + r.getIdSimulacion() + "): "
                + (r.isPruebaCorrecta() ? "CORRECTA" : "FALLIDA"));
        System.out.println("Detalle: " + r.getError());
    }

    /**
     * Modo automático: los cuatro mecanismos de cola con sus repeticiones, las dos pruebas
     * complementarias y el resumen final. Si una prueba falla, se conservan sus resultados y se sigue.
     */
    public List<ResultadoPrueba> ejecutarTodasLasPruebas() {
        reiniciarResultados();
        int repeticiones = configuracion.getCantidadRepeticiones();
        for (String mecanismo : SistemaImpresion.MECANISMOS_COLA) {
            System.out.println("Mecanismo: " + mecanismo);
            comparativos.put(mecanismo, ejecutarRepeticiones(mecanismo, repeticiones));
        }

        System.out.println("Pruebas complementarias:");
        complementarios.add(ejecutarPruebaPasoMensajes());
        complementarios.add(ejecutarPruebaOperacionesAtomicas());
        for (ResultadoPrueba r : complementarios) {
            System.out.println("  [" + r.getMecanismo() + "] " + r.getIdSimulacion() + ": "
                    + (r.isPruebaCorrecta() ? "correcta" : "FALLIDA"));
        }

        generarResumenFinal();
        return obtenerUltimosResultados();
    }

    public List<ResultadoPrueba> obtenerUltimosResultados() {
        List<ResultadoPrueba> todos = new ArrayList<>();
        comparativos.values().forEach(todos::addAll);
        todos.addAll(complementarios);
        return todos;
    }

    // ----- Pruebas complementarias -----

    public ResultadoPrueba ejecutarPruebaPasoMensajes() {
        return ejecutarComplementaria(PRUEBA_PASO_MENSAJES, this::probarPasoMensajes);
    }

    public ResultadoPrueba ejecutarPruebaOperacionesAtomicas() {
        return ejecutarComplementaria(PRUEBA_OPERACIONES_ATOMICAS, this::probarOperacionesAtomicas);
    }

    /** Prepara el registro, ejecuta la prueba y guarda sus archivos; si falla, conserva el resultado parcial. */
    private ResultadoPrueba ejecutarComplementaria(String nombre, PruebaComplementaria prueba) {
        String idSimulacion = "SIN-ID";
        Registro registro = null;
        boolean interrumpido = false;
        ResultadoPrueba resultado;
        try {
            idSimulacion = Registro.siguienteIdSimulacion(carpetaRaiz);
            registro = new Registro(carpetaRaiz, idSimulacion);
            registro.crearCarpetaSimulacion();
            resultado = prueba.ejecutar(idSimulacion, registro);
        } catch (Exception e) {
            configuracion.desbloquear();
            interrumpido = e instanceof InterruptedException;
            resultado = new ResultadoPrueba("PRB-" + idSimulacion, idSimulacion, nombre, 1,
                    configuracion.getCantidadUsuarios());
            resultado.setPruebaCorrecta(false);
            resultado.setError("La prueba falló: " + e);
        }
        if (registro != null) {
            try {
                registro.guardarResultados(resultado);
            } catch (IOException e) {
                resultado.setPruebaCorrecta(false);
                resultado.setError(resultado.getError() + "; no se pudieron guardar los archivos: " + e.getMessage());
            }
        }
        if (interrumpido) {
            Thread.currentThread().interrupt();
        }
        return resultado;
    }

    /**
     * Paso de mensajes: usuarios -> canal -> servidor, sin impresora. Se inyecta un duplicado a propósito.
     * Criterios aplicables: CP01, CP02 y CP07.
     */
    private ResultadoPrueba probarPasoMensajes(String idSimulacion, Registro registro)
            throws InterruptedException {
        int cantidadUsuarios = configuracion.getCantidadUsuarios();
        int documentos = configuracion.getDocumentosPorUsuario();
        int total = configuracion.getTotalDocumentos();

        OperacionesAtomicas ops = new OperacionesAtomicas();
        Estadisticas est = new Estadisticas(ops);
        MensajesImpresion canal = new MensajesImpresion();
        ColaImpresion cola = new ColaMonitor(total + 1); // cabe todo: el servidor nunca espera
        ServidorImpresion servidor = new ServidorImpresion(canal, cola, registro, est, ops);

        Thread hiloServidor = new Thread(servidor, "Servidor");
        List<Thread> hilosUsuarios = new ArrayList<>();
        for (int i = 1; i <= cantidadUsuarios; i++) {
            hilosUsuarios.add(new Thread(new Usuario(i, documentos, canal, configuracion, ops), "Usuario-U" + i));
        }

        registro.registrarOperacion(Registro.SIMULACION_INICIADA, null, null,
                "Prueba de paso de mensajes: " + cantidadUsuarios + " usuarios x " + documentos
                        + " documentos y un duplicado inyectado");
        configuracion.bloquear();
        try {
            est.iniciarMedicion();
            hiloServidor.start();
            for (Thread hilo : hilosUsuarios) {
                hilo.start();
            }
            for (Thread hilo : hilosUsuarios) {
                hilo.join();
            }
            // Se inyecta a propósito un duplicado de la primera solicitud del usuario 1
            canal.enviarSolicitud(new SolicitudImpresion("U1-D1", "U1", "Documento_duplicado", 1));
            ops.incrementarDocumentosGenerados();
            ops.incrementarSolicitudesEnviadas();
            canal.enviarFinUsuarios();
            hiloServidor.join();
            est.finalizarMedicion();
        } finally {
            configuracion.desbloquear();
        }
        est.registrarEstadoFinalCola(cola.cantidadTrabajos(), cola.obtenerOcupacionMaxima());

        // La cola debe estar cerrada: FIN_USUARIOS se procesó después de todos los mensajes anteriores
        boolean colaCerrada = !cola.agregarTrabajo(new TrabajoImpresion(
                new SolicitudImpresion("PRUEBA-CIERRE", "U0", "Documento_cierre", 1)));

        // Se retiran los trabajos en orden FIFO y se comprueba el orden de cada usuario
        List<TrabajoImpresion> enCola = new ArrayList<>();
        if (colaCerrada) {
            TrabajoImpresion trabajo;
            while ((trabajo = cola.obtenerSiguienteTrabajo()) != null) {
                enCola.add(trabajo);
            }
        }
        Map<String, Integer> ultimoPorUsuario = new LinkedHashMap<>();
        boolean ordenCorrecto = true;
        for (TrabajoImpresion trabajo : enCola) {
            String id = trabajo.getIdTrabajo();
            int numero = Integer.parseInt(id.substring(id.indexOf("-D") + 2));
            int esperado = ultimoPorUsuario.getOrDefault(trabajo.getIdUsuario(), 0) + 1;
            if (numero != esperado) {
                ordenCorrecto = false;
            }
            ultimoPorUsuario.put(trabajo.getIdUsuario(), numero);
        }

        List<String> fallos = new ArrayList<>();
        if (ops.getDocumentosGenerados() != total + 1 || ops.getSolicitudesEnviadas() != total + 1
                || ops.getSolicitudesRecibidas() != ops.getSolicitudesEnviadas()) {
            fallos.add("CP07: generados=" + ops.getDocumentosGenerados() + ", enviados="
                    + ops.getSolicitudesEnviadas() + ", recibidos=" + ops.getSolicitudesRecibidas()
                    + " (se esperaban " + (total + 1) + " en los tres)");
        }
        if (ops.getSolicitudesDuplicadas() != 1) {
            fallos.add("CP02: se esperaba detectar 1 duplicado y se detectaron " + ops.getSolicitudesDuplicadas());
        }
        if (ops.getTrabajosAceptados() != total) {
            fallos.add("CP02: se esperaban " + total + " trabajos aceptados y hubo " + ops.getTrabajosAceptados());
        }
        if (est.calcularTrabajosPerdidos() != 0) {
            fallos.add("CP01: hay " + est.calcularTrabajosPerdidos() + " trabajos perdidos");
        }
        if (est.getTrabajosPendientes() != total || enCola.size() != total) {
            fallos.add("CP01: en la cola había " + est.getTrabajosPendientes()
                    + " trabajos y se retiraron " + enCola.size() + " (se esperaban " + total + ")");
        }
        if (!ordenCorrecto) {
            fallos.add("Orden: los trabajos de un usuario no llegaron en el orden en que los envió");
        }
        if (!colaCerrada) {
            fallos.add("Cierre: la cola no se cerró después de FIN_USUARIOS");
        }
        if (servidor.huboFallo()) {
            fallos.add("El servidor registró una interrupción o un error");
        }

        ResultadoPrueba r = est.obtenerResultados("PRB-" + idSimulacion, idSimulacion,
                PRUEBA_PASO_MENSAJES, 1, cantidadUsuarios);
        r.setPruebaCorrecta(fallos.isEmpty());
        r.setError(fallos.isEmpty() ? "Ninguno" : String.join("; ", fallos));
        registro.registrarOperacion(Registro.SIMULACION_FINALIZADA, null, null,
                fallos.isEmpty() ? "Prueba de paso de mensajes correcta" : "Prueba de paso de mensajes fallida");
        return r;
    }

    /**
     * Operaciones atómicas: varios hilos incrementan a la vez todos los contadores
     * y se comprueba que los totales sean exactos. Criterio aplicable: CP07.
     */
    private ResultadoPrueba probarOperacionesAtomicas(String idSimulacion, Registro registro)
            throws InterruptedException {
        final int cantidadHilos = 8;
        final int iteraciones = 10_000;
        final int esperado = cantidadHilos * iteraciones;

        OperacionesAtomicas ops = new OperacionesAtomicas();
        CountDownLatch largada = new CountDownLatch(1);
        List<Thread> hilos = new ArrayList<>();
        for (int i = 1; i <= cantidadHilos; i++) {
            Thread hilo = new Thread(() -> {
                try {
                    largada.await(); // todos arrancan juntos para que compitan
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int j = 0; j < iteraciones; j++) {
                    ops.incrementarDocumentosGenerados();
                    ops.incrementarSolicitudesEnviadas();
                    ops.incrementarSolicitudesRecibidas();
                    ops.incrementarSolicitudesDuplicadas();
                    ops.incrementarTrabajosAceptados();
                    ops.incrementarTrabajosCompletados();
                    ops.incrementarTrabajosFallidos();
                    ops.incrementarPaginasImpresas(2);
                }
            }, "Contador-" + i);
            hilos.add(hilo);
            hilo.start();
        }

        registro.registrarOperacion(Registro.SIMULACION_INICIADA, null, null,
                "Prueba de operaciones atómicas: " + cantidadHilos + " hilos x " + iteraciones + " iteraciones");
        long inicio = System.nanoTime();
        largada.countDown();
        for (Thread hilo : hilos) {
            hilo.join();
        }
        double segundos = (System.nanoTime() - inicio) / 1_000_000_000.0;

        List<String> fallos = new ArrayList<>();
        comprobar(fallos, "documentosGenerados", ops.getDocumentosGenerados(), esperado);
        comprobar(fallos, "solicitudesEnviadas", ops.getSolicitudesEnviadas(), esperado);
        comprobar(fallos, "solicitudesRecibidas", ops.getSolicitudesRecibidas(), esperado);
        comprobar(fallos, "solicitudesDuplicadas", ops.getSolicitudesDuplicadas(), esperado);
        comprobar(fallos, "trabajosAceptados", ops.getTrabajosAceptados(), esperado);
        comprobar(fallos, "trabajosCompletados", ops.getTrabajosCompletados(), esperado);
        comprobar(fallos, "trabajosFallidos", ops.getTrabajosFallidos(), esperado);
        comprobar(fallos, "paginasImpresas", ops.getPaginasImpresas(), esperado * 2);

        // Los valores se guardan antes de reiniciar los contadores
        ResultadoPrueba r = new ResultadoPrueba("PRB-" + idSimulacion, idSimulacion,
                PRUEBA_OPERACIONES_ATOMICAS, 1, cantidadHilos);
        r.setTrabajosGenerados(ops.getDocumentosGenerados());
        r.setTrabajosRecibidos(ops.getSolicitudesRecibidas());
        r.setSolicitudesDuplicadas(ops.getSolicitudesDuplicadas());
        r.setTrabajosAceptados(ops.getTrabajosAceptados());
        r.setTrabajosCompletados(ops.getTrabajosCompletados());
        r.setTrabajosFallidos(ops.getTrabajosFallidos());
        r.setPaginasImpresas(ops.getPaginasImpresas());
        r.setTiempoTotal(segundos);

        // Además se comprueba que reiniciarContadores() deje todo en cero
        ops.reiniciarContadores();
        int suma = ops.getDocumentosGenerados() + ops.getSolicitudesEnviadas()
                + ops.getSolicitudesRecibidas() + ops.getSolicitudesDuplicadas()
                + ops.getTrabajosAceptados() + ops.getTrabajosCompletados()
                + ops.getTrabajosFallidos() + ops.getPaginasImpresas();
        if (suma != 0) {
            fallos.add("CP07: reiniciarContadores() no dejó todos los contadores en cero");
        }

        r.setPruebaCorrecta(fallos.isEmpty());
        r.setError(fallos.isEmpty() ? "Ninguno" : String.join("; ", fallos));
        registro.registrarOperacion(Registro.SIMULACION_FINALIZADA, null, null,
                fallos.isEmpty() ? "Prueba de operaciones atómicas correcta" : "Prueba de operaciones atómicas fallida");
        return r;
    }

    private static void comprobar(List<String> fallos, String contador, int obtenido, int esperado) {
        if (obtenido != esperado) {
            fallos.add("CP07: " + contador + "=" + obtenido + " (se esperaba " + esperado + ")");
        }
    }

    // ----- Comparación y resumen -----

    /**
     * Una fila por mecanismo de cola. Los promedios usan solo las repeticiones válidas;
     * si ninguna fue válida, el mecanismo se muestra como "No comparable".
     */
    public List<String[]> compararResultados() {
        List<String[]> filas = new ArrayList<>();
        for (Map.Entry<String, List<ResultadoPrueba>> entrada : comparativos.entrySet()) {
            List<ResultadoPrueba> todas = entrada.getValue();
            List<ResultadoPrueba> validas = todas.stream().filter(ResultadoPrueba::isPruebaCorrecta).toList();
            String fallidas = String.valueOf(todas.size() - validas.size());
            if (validas.isEmpty()) {
                filas.add(new String[] {entrada.getKey(), "0", fallidas, "No comparable",
                        "No comparable", "No comparable", "No comparable", "No comparable"});
            } else {
                filas.add(new String[] {
                    entrada.getKey(),
                    String.valueOf(validas.size()),
                    fallidas,
                    promedio(validas, ResultadoPrueba::getTiempoTotal, "No aplicable"),
                    promedio(validas, ResultadoPrueba::getEsperaPromedio, "No aplicable"),
                    promedio(validas, ResultadoPrueba::getRendimiento, "No aplicable"),
                    promedio(validas, ResultadoPrueba::getTiempoCPU, "No disponible"),
                    String.valueOf(validas.stream().mapToInt(ResultadoPrueba::getOcupacionMaxima).max().orElse(0))
                });
            }
        }
        return filas;
    }

    private static String promedio(List<ResultadoPrueba> resultados,
                                   Function<ResultadoPrueba, Double> extractor, String sinDato) {
        OptionalDouble media = resultados.stream().map(extractor).filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue).average();
        return media.isPresent() ? String.format(Locale.US, "%.2f", media.getAsDouble()) : sinDato;
    }

    /** Muestra la comparación, las repeticiones fallidas por separado y las pruebas complementarias. */
    public void generarResumenFinal() {
        if (comparativos.isEmpty() && complementarios.isEmpty()) {
            System.out.println("Todavía no hay resultados. Ejecuta primero una simulación o todas las pruebas.");
            return;
        }
        System.out.println();
        System.out.println("========== RESUMEN FINAL ==========");

        if (!comparativos.isEmpty()) {
            List<String[]> filas = compararResultados();
            String formato = "%-12s %8s %8s %14s %14s %14s %14s %10s%n";
            System.out.printf(formato, (Object[]) ENCABEZADOS_CONSOLA);
            for (String[] fila : filas) {
                System.out.printf(formato, (Object[]) fila);
            }
            System.out.println("Los promedios usan solo las repeticiones válidas. Los mismos datos de entrada");
            System.out.println("(semilla fija) no garantizan el mismo intercalado de los hilos entre ejecuciones.");

            System.out.println("Repeticiones fallidas (se muestran por separado):");
            boolean hayFallidas = false;
            for (List<ResultadoPrueba> lista : comparativos.values()) {
                for (ResultadoPrueba r : lista) {
                    if (!r.isPruebaCorrecta()) {
                        hayFallidas = true;
                        System.out.println("  - " + r.getIdSimulacion() + " [" + r.getMecanismo()
                                + ", repetición " + r.getRepeticion() + "]: " + r.getError());
                    }
                }
            }
            if (!hayFallidas) {
                System.out.println("  Ninguna.");
            }

            try {
                new Registro(carpetaRaiz, "RESUMEN").guardarResumenComparativo(ENCABEZADOS_RESUMEN, filas);
                System.out.println("Resumen comparativo guardado en " + carpetaRaiz.resolve("resumen_comparativo.csv"));
            } catch (IOException e) {
                System.out.println("No se pudo guardar el resumen comparativo: " + e.getMessage());
            }
        }

        if (!complementarios.isEmpty()) {
            System.out.println("Pruebas complementarias (no forman parte de la comparación de rendimiento):");
            for (ResultadoPrueba r : complementarios) {
                System.out.println("  " + r.getMecanismo() + " (" + r.getIdSimulacion() + "): "
                        + (r.isPruebaCorrecta() ? "CORRECTA" : "FALLIDA") + " | " + r.getError());
            }
        }
    }
	
}