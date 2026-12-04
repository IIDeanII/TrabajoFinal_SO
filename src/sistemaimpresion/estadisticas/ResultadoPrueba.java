package sistemaimpresion.estadisticas;

/**
 * Conserva los resultados de una ejecución. No calcula nada: guarda lo que
 * Estadisticas ya midió y lo que GestorPruebas concluyó al evaluar los criterios.
 * Los valores de tipo Double valen null cuando "no aplica" o "no está disponible".
 */
public class ResultadoPrueba {

    private final String idPrueba;
    private final String idSimulacion;
    private final String mecanismo;
    private final int repeticion;
    private final int usuarios;

    private int trabajosGenerados;
    private int trabajosRecibidos;
    private int solicitudesDuplicadas;
    private int trabajosAceptados;
    private int trabajosCompletados;
    private int trabajosFallidos;
    private int trabajosPendientes;
    private int trabajosPerdidos;
    private int paginasImpresas;
    private int ocupacionMaxima;
    private Double porcentajeCompletado;   // porcentaje; null si no hay trabajos aceptados
    private double tiempoTotal;            // segundos
    private Double esperaPromedio;         // milisegundos; null si ningún trabajo empezó a imprimirse
    private Double tiempoCPU;              // milisegundos; null si la JVM no lo permite
    private Double rendimiento;            // trabajos completados por segundo
    private boolean pruebaCorrecta;
    private String error = "Sin evaluar";  // criterios que fallaron o motivo del fallo

    public ResultadoPrueba(String idPrueba, String idSimulacion, String mecanismo,
                           int repeticion, int usuarios) {
        this.idPrueba = idPrueba;
        this.idSimulacion = idSimulacion;
        this.mecanismo = mecanismo;
        this.repeticion = repeticion;
        this.usuarios = usuarios;
    }

    public String getIdPrueba() { return idPrueba; }
    public String getIdSimulacion() { return idSimulacion; }
    public String getMecanismo() { return mecanismo; }
    public int getRepeticion() { return repeticion; }
    public int getUsuarios() { return usuarios; }

    public int getTrabajosGenerados() { return trabajosGenerados; }
    public void setTrabajosGenerados(int valor) { this.trabajosGenerados = valor; }

    public int getTrabajosRecibidos() { return trabajosRecibidos; }
    public void setTrabajosRecibidos(int valor) { this.trabajosRecibidos = valor; }

    public int getSolicitudesDuplicadas() { return solicitudesDuplicadas; }
    public void setSolicitudesDuplicadas(int valor) { this.solicitudesDuplicadas = valor; }

    public int getTrabajosAceptados() { return trabajosAceptados; }
    public void setTrabajosAceptados(int valor) { this.trabajosAceptados = valor; }

    public int getTrabajosCompletados() { return trabajosCompletados; }
    public void setTrabajosCompletados(int valor) { this.trabajosCompletados = valor; }

    public int getTrabajosFallidos() { return trabajosFallidos; }
    public void setTrabajosFallidos(int valor) { this.trabajosFallidos = valor; }

    public int getTrabajosPendientes() { return trabajosPendientes; }
    public void setTrabajosPendientes(int valor) { this.trabajosPendientes = valor; }

    public int getTrabajosPerdidos() { return trabajosPerdidos; }
    public void setTrabajosPerdidos(int valor) { this.trabajosPerdidos = valor; }

    public int getPaginasImpresas() { return paginasImpresas; }
    public void setPaginasImpresas(int valor) { this.paginasImpresas = valor; }

    public int getOcupacionMaxima() { return ocupacionMaxima; }
    public void setOcupacionMaxima(int valor) { this.ocupacionMaxima = valor; }

    public Double getPorcentajeCompletado() { return porcentajeCompletado; }
    public void setPorcentajeCompletado(Double valor) { this.porcentajeCompletado = valor; }

    public double getTiempoTotal() { return tiempoTotal; }
    public void setTiempoTotal(double valor) { this.tiempoTotal = valor; }

    public Double getEsperaPromedio() { return esperaPromedio; }
    public void setEsperaPromedio(Double valor) { this.esperaPromedio = valor; }

    public Double getTiempoCPU() { return tiempoCPU; }
    public void setTiempoCPU(Double valor) { this.tiempoCPU = valor; }

    public Double getRendimiento() { return rendimiento; }
    public void setRendimiento(Double valor) { this.rendimiento = valor; }

    public boolean isPruebaCorrecta() { return pruebaCorrecta; }
    public void setPruebaCorrecta(boolean valor) { this.pruebaCorrecta = valor; }

    public String getError() { return error; }
    public void setError(String valor) { this.error = valor; }
}