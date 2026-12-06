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

## Mecanismos implementados

| Mecanismo | Dónde se usa |
|---|---|
| Semáforos | `ColaSemaforos` (espacios libres, trabajos disponibles y exclusión mutua) |
| Monitores | `ColaMonitor` (`synchronized`, `wait()` y `notifyAll()`) |
| Mutex | `ColaMutex` (`ReentrantLock` con dos `Condition`) |
| Spinlocks | `ColaSpinlock` (`AtomicBoolean` y `compareAndSet`) |
| Paso de mensajes | `MensajesImpresion` (canal entre usuarios y servidor) |
| Operaciones atómicas | `OperacionesAtomicas` (contadores con `AtomicInteger`) |

Las cuatro colas implementan la misma interfaz, `ColaImpresion`, y se comparan con la misma carga de trabajo.

## Estructura del proyecto

```
SistemaImpresion/
├── src/sistemaimpresion/
│   ├── modelo/           SolicitudImpresion, TrabajoImpresion, EstadoTrabajo, EstadoImpresora
│   ├── sistema/          ConfiguracionSimulacion, SistemaImpresion, ServidorImpresion, Usuario, Impresora
│   ├── sincronizacion/   ColaImpresion, ColaSemaforos, ColaMonitor, ColaMutex, ColaSpinlock,
│   │                     MensajesImpresion, MensajeImpresion, TipoMensaje, OperacionesAtomicas
│   ├── estadisticas/     Estadisticas, ResultadoPrueba, Registro
│   ├── pruebas/          GestorPruebas
│   └── principal/        Main (consola), VentanaPrincipal (interfaz gráfica Swing)
├── registros/            Archivos generados por las simulaciones
└── out/                  Archivos compilados
```

## Compilar y ejecutar

Requiere JDK 17 o superior.

Desde la carpeta `SistemaImpresion`:

**Linux / macOS**

```bash
javac -d out $(find src -name "*.java")
java -cp out sistemaimpresion.VentanaPrincipal   # interfaz gráfica (Swing)
java -cp out sistemaimpresion.Main               # menú de consola
```

**Windows (PowerShell)**

```powershell
javac -d out (Get-ChildItem -Recurse src -Filter *.java).FullName
java -cp out sistemaimpresion.VentanaPrincipal   # interfaz gráfica (Swing)
java -cp out sistemaimpresion.Main               # menú de consola
```

## Uso

La interfaz gráfica tiene un panel de configuración, ejecución de pruebas manuales o completas, una pestaña de comparación con gráfico de barras, el detalle de cada prueba y el registro en vivo. El menú de consola permite ver o modificar la configuración (usuarios, documentos, capacidad de la cola,
páginas, tiempo por página, repeticiones, intervalos), ejecutar una prueba manual
(con interrupción simulada opcional), ejecutar todas las pruebas y ver el resumen final.

Los registros de cada simulación y el `resumen_comparativo.csv` se guardan en la carpeta `registros/`.

## Criterios de verificación

| Criterio | Qué verifica |
|---|---|
| CP01 | No existen trabajos perdidos |
| CP02 | No existen trabajos duplicados |
| CP03 | Se respeta la capacidad máxima de la cola |
| CP04 | Se garantiza la exclusión mutua (comprobación indirecta) |
| CP05 | Los estados de los trabajos se actualizan correctamente |
| CP06 | En un cierre normal se procesan todos los trabajos aceptados |
| CP07 | Los contadores reflejan correctamente las operaciones |

Una prueba solo es válida si cumple los criterios que le corresponden. Una prueba interrumpida siempre se marca como fallida. Las pruebas complementarias verifican el **paso de mensajes** (con un duplicado inyectado a propósito) y las **operaciones atómicas** (8 hilos × 10 000 incrementos por contador).

## Resultados

Ejecución completa con la configuración predeterminada (promedio de 3 repeticiones válidas por mecanismo):

| Mecanismo | Válidas | Fallidas | Tiempo total (s) | Espera promedio (ms) | Rendimiento (trabajos/s) | CPU (ms) | Cola máx. |
|---|---|---|---|---|---|---|---|
| Semáforos | 3 | 0 | 23.11 | 6143.74 | 0.65 | 10.42 | 5 |
| Monitores | 3 | 0 | 23.03 | 6136.45 | 0.65 | 20.83 | 5 |
| Mutex | 3 | 0 | 23.07 | 6145.52 | 0.65 | 15.63 | 5 |
| Spinlocks | 3 | 0 | 22.75 | 6038.86 | 0.66 | 760.42 | 5 |

- Las 12 simulaciones fueron válidas y las dos pruebas complementarias fueron correctas.
- El tiempo total, la espera y el rendimiento son casi iguales en los cuatro mecanismos: la impresora (500 ms por página) es el cuello de botella.
- La diferencia está en el uso de CPU: los spinlocks consumen mucho más por la espera activa. Los valores de los otros tres están al nivel de la resolución del reloj de CPU y no se distinguen entre sí.

