package sistemaimpresion;

import java.util.Scanner;

import sistemaimpresion.pruebas.GestorPruebas;
import sistemaimpresion.sistema.ConfiguracionSimulacion;

/** Menú de consola del administrador: configuración, pruebas manuales y automáticas. */
public class Main {

    public static void main(String[] args) {
        ConfiguracionSimulacion configuracion = new ConfiguracionSimulacion();
        GestorPruebas gestor = new GestorPruebas(configuracion);
        Scanner in = new Scanner(System.in);
        boolean salir = false;
        while (!salir) {
            System.out.println();
            System.out.println("===== Sistema de impresión concurrente =====");
            System.out.println("1. Ver configuración");
            System.out.println("2. Modificar configuración");
            System.out.println("3. Restablecer valores predeterminados");
            System.out.println("4. Ejecutar una prueba manual");
            System.out.println("5. Ejecutar todas las pruebas");
            System.out.println("6. Mostrar resumen final");
            System.out.println("0. Salir");
            switch (leerEntero(in, "Opción: ")) {
                case 1 -> System.out.println(configuracion.obtenerConfiguracion());
                case 2 -> modificar(in, configuracion);
                case 3 -> {
                    configuracion.restablecerValoresPredeterminados();
                    System.out.println("Valores predeterminados restablecidos.");
                }
                case 4 -> manual(in, gestor);
                case 5 -> gestor.ejecutarTodasLasPruebas();
                case 6 -> gestor.generarResumenFinal();
                case 0 -> salir = true;
                default -> System.out.println("Opción no válida.");
            }
        }
    }

    private static void modificar(Scanner in, ConfiguracionSimulacion c) {
        try {
            c.actualizarConfiguracion(
                    leerEntero(in, "Usuarios (" + c.getCantidadUsuarios() + "): "),
                    leerEntero(in, "Documentos por usuario (" + c.getDocumentosPorUsuario() + "): "),
                    leerEntero(in, "Capacidad de la cola (" + c.getCapacidadCola() + "): "),
                    leerEntero(in, "Páginas mínimas (" + c.getMinPaginas() + "): "),
                    leerEntero(in, "Páginas máximas (" + c.getMaxPaginas() + "): "),
                    leerEntero(in, "Tiempo por página en ms (" + c.getTiempoPorPagina() + "): "),
                    leerEntero(in, "Repeticiones (" + c.getCantidadRepeticiones() + "): "),
                    leerEntero(in, "Intervalo mínimo en ms (" + c.getIntervaloMinimo() + "): "),
                    leerEntero(in, "Intervalo máximo en ms (" + c.getIntervaloMaximo() + "): "));
            System.out.println("Configuración actualizada.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("No se pudo actualizar: " + e.getMessage());
        }
    }

    private static void manual(Scanner in, GestorPruebas gestor) {
        System.out.println("1. Semáforos  2. Monitores  3. Mutex  4. Spinlocks");
        System.out.println("5. Paso de mensajes  6. Operaciones atómicas");
        int opcion = leerEntero(in, "Mecanismo: ");
        boolean interrumpir = false;
        long retardo = 0;
        if (opcion >= 1 && opcion <= 4) {
            interrumpir = leerEntero(in, "¿Simular interrupción? (1 = sí, 0 = no): ") == 1;
            if (interrumpir) {
                retardo = leerEntero(in, "Retardo de la interrupción en ms: ");
            }
        }
        try {
            gestor.ejecutarPruebaManual(opcion, interrumpir, retardo);
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
        }
    }

    private static int leerEntero(Scanner in, String mensaje) {
        while (true) {
            System.out.print(mensaje);
            if (!in.hasNextLine()) {
                return 0;
            }
            try {
                return Integer.parseInt(in.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Ingresa un número entero.");
            }
        }
    }
}
