package sistemaimpresion.modelo;

/** Estados por los que pasa un trabajo de impresión. */
public enum EstadoTrabajo {
    PENDIENTE,
    EN_IMPRESION,
    COMPLETADO,
    FALLIDO
}