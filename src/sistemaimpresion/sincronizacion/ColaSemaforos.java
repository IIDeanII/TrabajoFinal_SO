package sistemaimpresion.sincronizacion;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import sistemaimpresion.modelo.TrabajoImpresion;

/** Cola limitada que sincroniza con tres semáforos. */
public class ColaSemaforos implements ColaImpresion {

    /** Cada cuánto se revisa si la cola se cerró mientras se espera un permiso. */
    private static final long ESPERA_CIERRE_MS = 50;

    private final Queue<TrabajoImpresion> cola = new ArrayDeque<>();
    private final int capacidad;
    private final Semaphore espaciosDisponibles;
    private final Semaphore trabajosDisponibles = new Semaphore(0);
    private final Semaphore mutexCola = new Semaphore(1);
    private volatile boolean cerrada;
    private int ocupacionMaxima; // protegida por mutexCola

    public ColaSemaforos(int capacidad) {
        if (capacidad < 1) {
            throw new IllegalArgumentException("La capacidad debe ser mayor o igual a 1");
        }
        this.capacidad = capacidad;
        this.espaciosDisponibles = new Semaphore(capacidad);
    }

    @Override
    public boolean agregarTrabajo(TrabajoImpresion trabajo) throws InterruptedException {
        if (trabajo == null) {
            throw new IllegalArgumentException("El trabajo no puede ser null");
        }

        // 1. Esperar un espacio, revisando de vez en cuando si la cola se cerró
        while (!espaciosDisponibles.tryAcquire(ESPERA_CIERRE_MS, TimeUnit.MILLISECONDS)) {
            if (cerrada) {
                return false;
            }
        }

        // 2. Entrar a la sección crítica; si nos interrumpen, devolvemos el espacio
        try {
            mutexCola.acquire();
        } catch (InterruptedException e) {
            espaciosDisponibles.release();
            throw e;
        }

        boolean insertado = false;
        try {
            if (!cerrada) {
                trabajo.registrarIngresoCola();
                cola.add(trabajo);
                ocupacionMaxima = Math.max(ocupacionMaxima, cola.size());
                insertado = true;
            }
        } finally {
            if (!insertado) {
                espaciosDisponibles.release(); // el espacio no se usó
            }
            mutexCola.release();
        }

        // 3. Avisar al consumidor que hay un trabajo más
        if (insertado) {
            trabajosDisponibles.release();
        }
        return insertado;
    }

    @Override
    public TrabajoImpresion obtenerSiguienteTrabajo() throws InterruptedException {
        // 1. Esperar un trabajo; si la cola está cerrada y vacía, terminamos con null
        while (!trabajosDisponibles.tryAcquire(ESPERA_CIERRE_MS, TimeUnit.MILLISECONDS)) {
            if (cerrada && estaVacia()) {
                return null;
            }
        }

        // 2. Sección crítica; si nos interrumpen, devolvemos el permiso de trabajo
        try {
            mutexCola.acquire();
        } catch (InterruptedException e) {
            trabajosDisponibles.release();
            throw e;
        }

        TrabajoImpresion trabajo;
        try {
            trabajo = cola.remove();
        } finally {
            mutexCola.release();
        }

        // 3. Liberar el espacio para el productor
        espaciosDisponibles.release();
        return trabajo;
    }

    @Override
    public boolean estaVacia() {
        mutexCola.acquireUninterruptibly();
        try {
            return cola.isEmpty();
        } finally {
            mutexCola.release();
        }
    }

    @Override
    public boolean estaLlena() {
        mutexCola.acquireUninterruptibly();
        try {
            return cola.size() >= capacidad;
        } finally {
            mutexCola.release();
        }
    }

    @Override
    public int cantidadTrabajos() {
        mutexCola.acquireUninterruptibly();
        try {
            return cola.size();
        } finally {
            mutexCola.release();
        }
    }

    @Override
    public void cerrar() {
        cerrada = true; // no se insertan trabajos ficticios ni se tocan los semáforos
    }

    @Override
    public int obtenerOcupacionMaxima() {
        mutexCola.acquireUninterruptibly();
        try {
            return ocupacionMaxima;
        } finally {
            mutexCola.release();
        }
    }
}