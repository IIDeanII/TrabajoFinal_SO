package sistemaimpresion.sincronizacion;

import sistemaimpresion.modelo.TrabajoImpresion;

/**
 * Contrato común de las cuatro colas. Todas deben respetar:
 * orden FIFO, capacidad máxima, ninguna inserción después del cierre
 * y operaciones bloqueantes que respeten las interrupciones.
 */
public interface ColaImpresion {

    /**
     * Espera a que haya espacio y agrega el trabajo.
     * Devuelve false si la cola está cerrada.
     */
    boolean agregarTrabajo(TrabajoImpresion trabajo) throws InterruptedException;

    /**
     * Espera a que haya un trabajo y lo retira.
     * Devuelve null si la cola está cerrada y vacía.
     */
    TrabajoImpresion obtenerSiguienteTrabajo() throws InterruptedException;

    boolean estaVacia();

    boolean estaLlena();

    int cantidadTrabajos();

    /** Cierra la cola: no admite inserciones, pero se pueden retirar los trabajos que quedan. */
    void cerrar();

    /** Mayor cantidad de trabajos pendientes que llegó a haber a la vez. */
    int obtenerOcupacionMaxima();
}