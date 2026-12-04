# Sistema de impresión concurrente (Trabajo Final de Sistemas Operativos)

Simulación en Java de un sistema de impresión con varios usuarios que envían
documentos a un servidor, el cual los encola para una única impresora.
Compara cuatro mecanismos de sincronización de la cola y dos pruebas complementarias.

## Arquitectura

| Paquete | Contenido |
|---|---|
| `sistema` | `SistemaImpresion` (ciclo de vida de una simulación), `Usuario`, `ServidorImpresion`, `Impresora`, `ConfiguracionSimulacion` |
| `sincronizacion` | Colas con **semáforos**, **monitores**, **mutex** y **spinlocks**; canal de **paso de mensajes**; **operaciones atómicas** |
| `modelo` | `SolicitudImpresion`, `TrabajoImpresion`, estados |
| `estadisticas` | Métricas, `ResultadoPrueba` y registro de eventos en archivos |
| `pruebas` | `GestorPruebas`: pruebas manuales, automáticas y resumen comparativo |

Flujo: los hilos `Usuario` envían solicitudes por el canal de mensajes → el hilo `Servidor`
las valida y las encola → el hilo `Impresora` las toma de la cola e imprime.

## Compilar y ejecutar

Requiere JDK 17 o superior.

```bash
javac -d out $(find src -name "*.java")
java -cp out sistemaimpresion.VentanaPrincipal   # interfaz gráfica (Swing)
java -cp out sistemaimpresion.Main               # menú de consola
```

## Uso

La interfaz gráfica tiene un panel de configuración, ejecución de pruebas manuales o completas, una pestaña de comparación con gráfico de barras, el detalle de cada prueba y el registro en vivo. El menú de consola permite ver o modificar la configuración (usuarios, documentos, capacidad de la cola,
páginas, tiempo por página, repeticiones, intervalos), ejecutar una prueba manual
(con interrupción simulada opcional), ejecutar todas las pruebas y ver el resumen final.

Los registros de cada simulación y el `resumen_comparativo.csv` se guardan en la carpeta `registros/`.
