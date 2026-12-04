package sistemaimpresion.sincronizacion;

import java.util.ArrayDeque;
import java.util.Queue;

import sistemaimpresion.modelo.TrabajoImpresion;

/** Cola limitada que sincroniza con un monitor: synchronized, wait() y notifyAll(). */
public class ColaMonitor implements ColaImpresion {

    private final Queue<TrabajoImpresion> cola = new ArrayDeque<>();
    private final int capacidad;
    private boolean cerrada;
    private int ocupacionMaxima;

    public ColaMonitor(int capacidad) {
        if (capacidad < 1) {
            throw new IllegalArgumentException("La capacidad debe ser mayor o igual a 1");
        }
        this.capacidad = capacidad;
    }

    @Override
    public synchronized boolean agregarTrabajo(TrabajoImpresion trabajo) throws InterruptedException {
        if (trabajo == null) {
            throw new IllegalArgumentException("El trabajo no puede ser null");
        }
        // La condición se vuelve a comprobar después de cada despertar
        while (cola.size() >= capacidad && !cerrada) {
            wait();
        }
        if (cerrada) {
            return false;
        }
        trabajo.registrarIngresoCola();
        cola.add(trabajo);
        ocupacionMaxima = Math.max(ocupacionMaxima, cola.size());
        notifyAll();
        return true;
    }

    @Override
    public synchronized TrabajoImpresion obtenerSiguienteTrabajo() throws InterruptedException {
        while (cola.isEmpty() && !cerrada) {
            wait();
        }
        if (cola.isEmpty()) {
            return null; // cerrada y vacía
        }
        TrabajoImpresion trabajo = cola.remove();
        notifyAll();
        return trabajo;
    }

    @Override
    public synchronized boolean estaVacia() {
        return cola.isEmpty();
    }

    @Override
    public synchronized boolean estaLlena() {
        return cola.size() >= capacidad;
    }

    @Override
    public synchronized int cantidadTrabajos() {
        return cola.size();
    }

    @Override
    public synchronized void cerrar() {
        cerrada = true;
        notifyAll(); // despierta a todos los hilos bloqueados
    }

    @Override
    public synchronized int obtenerOcupacionMaxima() {
        return ocupacionMaxima;
    }
}