package sistemaimpresion.sincronizacion;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import sistemaimpresion.modelo.TrabajoImpresion;

/** Cola limitada que sincroniza con un ReentrantLock y dos Condition. */
public class ColaMutex implements ColaImpresion {

    private final Queue<TrabajoImpresion> cola = new ArrayDeque<>();
    private final int capacidad;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition hayEspacio = lock.newCondition();
    private final Condition hayTrabajo = lock.newCondition();
    private boolean cerrada;      // protegida por lock
    private int ocupacionMaxima;  // protegida por lock

    public ColaMutex(int capacidad) {
        if (capacidad < 1) {
            throw new IllegalArgumentException("La capacidad debe ser mayor o igual a 1");
        }
        this.capacidad = capacidad;
    }

    @Override
    public boolean agregarTrabajo(TrabajoImpresion trabajo) throws InterruptedException {
        if (trabajo == null) {
            throw new IllegalArgumentException("El trabajo no puede ser null");
        }
        lock.lockInterruptibly();
        try {
            while (cola.size() >= capacidad && !cerrada) {
                hayEspacio.await();
            }
            if (cerrada) {
                return false;
            }
            trabajo.registrarIngresoCola();
            cola.add(trabajo);
            ocupacionMaxima = Math.max(ocupacionMaxima, cola.size());
            hayTrabajo.signal();
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public TrabajoImpresion obtenerSiguienteTrabajo() throws InterruptedException {
        lock.lockInterruptibly();
        try {
            while (cola.isEmpty() && !cerrada) {
                hayTrabajo.await();
            }
            if (cola.isEmpty()) {
                return null; // cerrada y vacía
            }
            TrabajoImpresion trabajo = cola.remove();
            hayEspacio.signal();
            return trabajo;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean estaVacia() {
        lock.lock();
        try {
            return cola.isEmpty();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean estaLlena() {
        lock.lock();
        try {
            return cola.size() >= capacidad;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int cantidadTrabajos() {
        lock.lock();
        try {
            return cola.size();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void cerrar() {
        lock.lock();
        try {
            cerrada = true;
            hayEspacio.signalAll();
            hayTrabajo.signalAll();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int obtenerOcupacionMaxima() {
        lock.lock();
        try {
            return ocupacionMaxima;
        } finally {
            lock.unlock();
        }
    }
}