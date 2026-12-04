package sistemaimpresion.sincronizacion;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;

import sistemaimpresion.modelo.TrabajoImpresion;

/**
 * Cola limitada que sincroniza con un spinlock (bloqueo activo) construido
 * con AtomicBoolean y compareAndSet(). El bloqueo solo se mantiene en
 * secciones críticas breves: nunca mientras se espera espacio o un trabajo.
 */
public class ColaSpinlock implements ColaImpresion {

    /** Intentos de giro rápido antes de ceder la CPU a otro hilo. */
    private static final int GIROS_ANTES_DE_CEDER = 100;
    /** Pausa entre reintentos cuando hay que esperar espacio o un trabajo. */
    private static final long PAUSA_ESPERA_MS = 1;

    private final Queue<TrabajoImpresion> cola = new ArrayDeque<>();
    private final int capacidad;
    private final AtomicBoolean bloqueo = new AtomicBoolean(false);
    private volatile boolean cerrada;
    private int ocupacionMaxima; // protegida por el bloqueo

    public ColaSpinlock(int capacidad) {
        if (capacidad < 1) {
            throw new IllegalArgumentException("La capacidad debe ser mayor o igual a 1");
        }
        this.capacidad = capacidad;
    }

    /** Gira hasta conseguir el bloqueo: compareAndSet(false, true) solo lo logra un hilo. */
    private void adquirirBloqueo() {
        int giros = 0;
        while (!bloqueo.compareAndSet(false, true)) {
            if (giros < GIROS_ANTES_DE_CEDER) {
                giros++;
                Thread.onSpinWait();
            } else {
                Thread.yield();
            }
        }
    }

    private void liberarBloqueo() {
        bloqueo.set(false);
    }

    @Override
    public boolean agregarTrabajo(TrabajoImpresion trabajo) throws InterruptedException {
        if (trabajo == null) {
            throw new IllegalArgumentException("El trabajo no puede ser null");
        }
        while (true) {
            adquirirBloqueo();
            try {
                if (cerrada) {
                    return false;
                }
                if (cola.size() < capacidad) {
                    trabajo.registrarIngresoCola();
                    cola.add(trabajo);
                    ocupacionMaxima = Math.max(ocupacionMaxima, cola.size());
                    return true;
                }
            } finally {
                liberarBloqueo();
            }
            // Cola llena: esperamos SIN el bloqueo. Si nos interrumpen, sleep lanza la excepción.
            Thread.sleep(PAUSA_ESPERA_MS);
        }
    }

    @Override
    public TrabajoImpresion obtenerSiguienteTrabajo() throws InterruptedException {
        while (true) {
            adquirirBloqueo();
            try {
                if (!cola.isEmpty()) {
                    return cola.remove();
                }
                if (cerrada) {
                    return null; // cerrada y vacía
                }
            } finally {
                liberarBloqueo();
            }
            // Cola vacía: esperamos SIN el bloqueo.
            Thread.sleep(PAUSA_ESPERA_MS);
        }
    }

    @Override
    public boolean estaVacia() {
        adquirirBloqueo();
        try {
            return cola.isEmpty();
        } finally {
            liberarBloqueo();
        }
    }

    @Override
    public boolean estaLlena() {
        adquirirBloqueo();
        try {
            return cola.size() >= capacidad;
        } finally {
            liberarBloqueo();
        }
    }

    @Override
    public int cantidadTrabajos() {
        adquirirBloqueo();
        try {
            return cola.size();
        } finally {
            liberarBloqueo();
        }
    }

    @Override
    public void cerrar() {
        cerrada = true; // volatile: los hilos que esperan lo ven en su próxima revisión
    }

    @Override
    public int obtenerOcupacionMaxima() {
        adquirirBloqueo();
        try {
            return ocupacionMaxima;
        } finally {
            liberarBloqueo();
        }
    }
}