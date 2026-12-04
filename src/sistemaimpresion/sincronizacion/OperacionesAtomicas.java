package sistemaimpresion.sincronizacion;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Única clase que guarda los contadores compartidos de una simulación.
 * Cada simulación crea su propia instancia.
 */
public class OperacionesAtomicas {

    private final AtomicInteger documentosGenerados = new AtomicInteger();
    private final AtomicInteger solicitudesEnviadas = new AtomicInteger();
    private final AtomicInteger solicitudesRecibidas = new AtomicInteger();
    private final AtomicInteger solicitudesDuplicadas = new AtomicInteger();
    private final AtomicInteger trabajosAceptados = new AtomicInteger();
    private final AtomicInteger trabajosCompletados = new AtomicInteger();
    private final AtomicInteger trabajosFallidos = new AtomicInteger();
    private final AtomicInteger paginasImpresas = new AtomicInteger();

    // Incrementadores
    public void incrementarDocumentosGenerados() { documentosGenerados.incrementAndGet(); }
    public void incrementarSolicitudesEnviadas() { solicitudesEnviadas.incrementAndGet(); }
    public void incrementarSolicitudesRecibidas() { solicitudesRecibidas.incrementAndGet(); }
    public void incrementarSolicitudesDuplicadas() { solicitudesDuplicadas.incrementAndGet(); }
    public void incrementarTrabajosAceptados() { trabajosAceptados.incrementAndGet(); }
    public void incrementarTrabajosCompletados() { trabajosCompletados.incrementAndGet(); }
    public void incrementarTrabajosFallidos() { trabajosFallidos.incrementAndGet(); }

    /** Suma las páginas de un documento completado. */
    public void incrementarPaginasImpresas(int paginas) { paginasImpresas.addAndGet(paginas); }

    // Consultas
    public int getDocumentosGenerados() { return documentosGenerados.get(); }
    public int getSolicitudesEnviadas() { return solicitudesEnviadas.get(); }
    public int getSolicitudesRecibidas() { return solicitudesRecibidas.get(); }
    public int getSolicitudesDuplicadas() { return solicitudesDuplicadas.get(); }
    public int getTrabajosAceptados() { return trabajosAceptados.get(); }
    public int getTrabajosCompletados() { return trabajosCompletados.get(); }
    public int getTrabajosFallidos() { return trabajosFallidos.get(); }
    public int getPaginasImpresas() { return paginasImpresas.get(); }

    /** Pone todos los contadores en cero. Solo se usa entre simulaciones. */
    public void reiniciarContadores() {
        documentosGenerados.set(0);
        solicitudesEnviadas.set(0);
        solicitudesRecibidas.set(0);
        solicitudesDuplicadas.set(0);
        trabajosAceptados.set(0);
        trabajosCompletados.set(0);
        trabajosFallidos.set(0);
        paginasImpresas.set(0);
    }
}