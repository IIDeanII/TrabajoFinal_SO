package sistemaimpresion.modelo;

/** Estados de la impresora durante una simulación. */
public enum EstadoImpresora {
    DISPONIBLE,   // creada, todavía no empieza a trabajar
    ESPERANDO,    // bloqueada esperando un trabajo en la cola
    IMPRIMIENDO,  // procesando un trabajo
    FINALIZADO    // terminó: la cola está cerrada y vacía
}