package sistemaimpresion;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

import sistemaimpresion.estadisticas.ResultadoPrueba;
import sistemaimpresion.pruebas.GestorPruebas;
import sistemaimpresion.sistema.ConfiguracionSimulacion;

/** Interfaz gráfica (Swing) del sistema de impresión concurrente. */
public class VentanaPrincipal extends JFrame {

    /** Escala de la interfaz: según el ancho de pantalla, o fija con -Dgui.escala=2.0 */
    private static final float ESCALA = calcularEscala();

    private static float calcularEscala() {
        String fija = System.getProperty("gui.escala");
        if (fija != null) {
            return Float.parseFloat(fija);
        }
        int ancho = java.awt.Toolkit.getDefaultToolkit().getScreenSize().width;
        return Math.max(1f, ancho / 1400f);
    }

    private static int esc(int valor) {
        return Math.round(valor * ESCALA);
    }

    private static final String[] MECANISMOS = {
        "1. Semáforos", "2. Monitores", "3. Mutex", "4. Spinlocks",
        "5. Paso de mensajes", "6. Operaciones atómicas"
    };
    private static final String[] COLUMNAS_RESUMEN = {
        "Mecanismo", "Válidas", "Fallidas", "Tiempo (s)", "Espera (ms)",
        "Rend. (tr/s)", "CPU (ms)", "Cola máx."
    };
    private static final String[] COLUMNAS_DETALLE = {
        "Simulación", "Mecanismo", "Rep.", "Resultado", "Completados", "Fallidos",
        "Tiempo (s)", "Detalle"
    };

    private final ConfiguracionSimulacion configuracion = new ConfiguracionSimulacion();
    private final GestorPruebas gestor = new GestorPruebas(configuracion);

    private final JSpinner usuarios = spinner(1, 1, 200);
    private final JSpinner documentos = spinner(1, 1, 200);
    private final JSpinner capacidad = spinner(1, 1, 200);
    private final JSpinner minPaginas = spinner(1, 1, ConfiguracionSimulacion.PAGINAS_MAXIMAS_PERMITIDAS);
    private final JSpinner maxPaginas = spinner(1, 1, ConfiguracionSimulacion.PAGINAS_MAXIMAS_PERMITIDAS);
    private final JSpinner tiempoPagina = spinner(0, 0, 10000);
    private final JSpinner repeticiones = spinner(1, 1, 50);
    private final JSpinner intervaloMin = spinner(0, 0, 10000);
    private final JSpinner intervaloMax = spinner(0, 0, 10000);

    private final JComboBox<String> comboMecanismo = new JComboBox<>(MECANISMOS);
    private final JCheckBox chkInterrupcion = new JCheckBox("Simular interrupción");
    private final JSpinner retardo = spinner(1000, 0, 60000);

    private final JButton btnManual = new JButton("Ejecutar prueba");
    private final JButton btnTodas = new JButton("Ejecutar todas las pruebas");
    private final JButton btnRestablecer = new JButton("Valores predeterminados");

    private final DefaultTableModel modeloResumen = new DefaultTableModel(COLUMNAS_RESUMEN, 0) {
        @Override public boolean isCellEditable(int f, int c) { return false; }
    };
    private final DefaultTableModel modeloDetalle = new DefaultTableModel(COLUMNAS_DETALLE, 0) {
        @Override public boolean isCellEditable(int f, int c) { return false; }
    };
    private final PanelGrafico grafico = new PanelGrafico();
    private final JTextArea log = new JTextArea();
    private final JLabel estado = new JLabel("Listo");

    public VentanaPrincipal() {
        super("Sistema de impresión concurrente");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        redirigirSalida();
        cargarConfiguracion();
        Font fuente = UIManager.getFont("Label.font");
        chkInterrupcion.setFont(fuente);
        comboMecanismo.setFont(fuente);
        btnManual.setFont(fuente);
        btnTodas.setFont(fuente);
        btnRestablecer.setFont(fuente);
        estado.setFont(fuente);

        JPanel raiz = new JPanel(new BorderLayout(10, 10));
        raiz.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        raiz.add(panelIzquierdo(), BorderLayout.WEST);
        raiz.add(panelCentral(), BorderLayout.CENTER);
        raiz.add(estado, BorderLayout.SOUTH);
        setContentPane(raiz);

        btnManual.addActionListener(e -> ejecutarManual());
        btnTodas.addActionListener(e -> ejecutarTodas());
        btnRestablecer.addActionListener(e -> {
            configuracion.restablecerValoresPredeterminados();
            cargarConfiguracion();
        });

        pack();
        java.awt.Dimension pantalla = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(esc(1000), pantalla.width * 9 / 10),
                Math.min(Math.max(getHeight(), esc(620)), pantalla.height * 9 / 10));
        setLocationRelativeTo(null);
    }

    // ---------- Construcción de la interfaz ----------

    private JPanel panelIzquierdo() {
        JPanel config = new JPanel(new GridBagLayout());
        config.setBorder(BorderFactory.createTitledBorder("Configuración"));
        String[] etiquetas = {"Usuarios", "Documentos por usuario", "Capacidad de la cola",
            "Páginas mínimas", "Páginas máximas", "Tiempo por página (ms)", "Repeticiones",
            "Intervalo mínimo (ms)", "Intervalo máximo (ms)"};
        JSpinner[] campos = {usuarios, documentos, capacidad, minPaginas, maxPaginas,
            tiempoPagina, repeticiones, intervaloMin, intervaloMax};
        for (int i = 0; i < etiquetas.length; i++) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = i;
            c.insets = new Insets(3, 5, 3, 5);
            c.anchor = GridBagConstraints.WEST;
            config.add(new JLabel(etiquetas[i]), c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            config.add(campos[i], c);
        }
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = etiquetas.length;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(8, 5, 5, 5);
        config.add(btnRestablecer, c);

        JPanel prueba = new JPanel(new GridBagLayout());
        prueba.setBorder(BorderFactory.createTitledBorder("Prueba manual"));
        GridBagConstraints p = new GridBagConstraints();
        p.gridx = 0;
        p.gridwidth = 2;
        p.fill = GridBagConstraints.HORIZONTAL;
        p.weightx = 1;
        p.insets = new Insets(3, 5, 3, 5);
        prueba.add(comboMecanismo, p);
        prueba.add(chkInterrupcion, p);
        p.gridwidth = 1;
        p.gridy = 2;
        p.weightx = 0;
        prueba.add(new JLabel("Retardo (ms)"), p);
        p.gridx = 1;
        p.weightx = 1;
        prueba.add(retardo, p);
        p.gridx = 0;
        p.gridy = 3;
        p.gridwidth = 2;
        prueba.add(btnManual, p);

        comboMecanismo.addActionListener(e -> {
            boolean cola = comboMecanismo.getSelectedIndex() < 4;
            chkInterrupcion.setEnabled(cola);
            retardo.setEnabled(cola);
        });

        JPanel todas = new JPanel(new BorderLayout());
        todas.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        todas.add(btnTodas, BorderLayout.CENTER);

        JPanel izquierdo = new JPanel();
        izquierdo.setLayout(new javax.swing.BoxLayout(izquierdo, javax.swing.BoxLayout.Y_AXIS));
        izquierdo.add(config);
        izquierdo.add(javax.swing.Box.createVerticalStrut(10));
        izquierdo.add(prueba);
        izquierdo.add(javax.swing.Box.createVerticalStrut(10));
        izquierdo.add(todas);
        izquierdo.add(javax.swing.Box.createVerticalGlue());
        izquierdo.setPreferredSize(new Dimension(esc(330), 100));
        return izquierdo;
    }

    private JTabbedPane panelCentral() {
        JTable tablaResumen = new JTable(modeloResumen);
        tablaResumen.setFont(UIManager.getFont("Label.font"));
        tablaResumen.getTableHeader().setFont(UIManager.getFont("Label.font"));
        tablaResumen.setRowHeight(esc(24));
        tablaResumen.setFillsViewportHeight(true);
        JTable tablaDetalle = new JTable(modeloDetalle);
        tablaDetalle.setFont(UIManager.getFont("Label.font"));
        tablaDetalle.getTableHeader().setFont(UIManager.getFont("Label.font"));
        tablaDetalle.setRowHeight(esc(22));
        tablaDetalle.setFillsViewportHeight(true);

        JPanel resumen = new JPanel(new BorderLayout(0, 10));
        resumen.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JScrollPane scrollResumen = new JScrollPane(tablaResumen);
        scrollResumen.setPreferredSize(new Dimension(400, esc(110)));
        resumen.add(scrollResumen, BorderLayout.NORTH);
        resumen.add(grafico, BorderLayout.CENTER);

        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, esc(12)));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Comparación", resumen);
        tabs.addTab("Detalle de pruebas", new JScrollPane(tablaDetalle));
        tabs.addTab("Registro", new JScrollPane(log));
        return tabs;
    }

    private static JSpinner spinner(int valor, int min, int max) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(valor, min, max, 1));
        Font f = UIManager.getFont("Label.font");
        s.setFont(f);
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField().setFont(f);
        return s;
    }

    // ---------- Configuración ----------

    private void cargarConfiguracion() {
        usuarios.setValue(configuracion.getCantidadUsuarios());
        documentos.setValue(configuracion.getDocumentosPorUsuario());
        capacidad.setValue(configuracion.getCapacidadCola());
        minPaginas.setValue(configuracion.getMinPaginas());
        maxPaginas.setValue(configuracion.getMaxPaginas());
        tiempoPagina.setValue((int) configuracion.getTiempoPorPagina());
        repeticiones.setValue(configuracion.getCantidadRepeticiones());
        intervaloMin.setValue((int) configuracion.getIntervaloMinimo());
        intervaloMax.setValue((int) configuracion.getIntervaloMaximo());
    }

    /** Aplica los valores de los campos. Devuelve false (y avisa) si no son válidos. */
    private boolean aplicarConfiguracion() {
        try {
            configuracion.actualizarConfiguracion(
                    (int) usuarios.getValue(), (int) documentos.getValue(),
                    (int) capacidad.getValue(), (int) minPaginas.getValue(),
                    (int) maxPaginas.getValue(), (int) tiempoPagina.getValue(),
                    (int) repeticiones.getValue(), (int) intervaloMin.getValue(),
                    (int) intervaloMax.getValue());
            return true;
        } catch (IllegalArgumentException | IllegalStateException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Configuración inválida",
                    JOptionPane.WARNING_MESSAGE);
            return false;
        }
    }

    // ---------- Ejecución ----------

    private void ejecutarManual() {
        if (!aplicarConfiguracion()) {
            return;
        }
        int opcion = comboMecanismo.getSelectedIndex() + 1;
        boolean interrumpir = opcion <= 4 && chkInterrupcion.isSelected();
        long espera = ((Number) retardo.getValue()).longValue();
        ejecutarEnSegundoPlano("Ejecutando " + MECANISMOS[opcion - 1] + "...",
                () -> gestor.ejecutarPruebaManual(opcion, interrumpir, espera));
    }

    private void ejecutarTodas() {
        if (!aplicarConfiguracion()) {
            return;
        }
        ejecutarEnSegundoPlano("Ejecutando todas las pruebas...", gestor::ejecutarTodasLasPruebas);
    }

    private void ejecutarEnSegundoPlano(String mensaje, Runnable tarea) {
        establecerOcupado(true, mensaje);
        Thread hilo = new Thread(() -> {
            String error = null;
            try {
                tarea.run();
            } catch (RuntimeException e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            String falla = error;
            SwingUtilities.invokeLater(() -> {
                actualizarResultados();
                establecerOcupado(false, falla == null ? "Listo" : "Error: " + falla);
                if (falla != null) {
                    JOptionPane.showMessageDialog(this, falla, "Error", JOptionPane.ERROR_MESSAGE);
                }
            });
        }, "Pruebas-GUI");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void establecerOcupado(boolean ocupado, String mensaje) {
        for (java.awt.Component c : new java.awt.Component[] {
            btnManual, btnTodas, btnRestablecer, usuarios, documentos, capacidad, minPaginas,
            maxPaginas, tiempoPagina, repeticiones, intervaloMin, intervaloMax, comboMecanismo,
            chkInterrupcion, retardo}) {
            c.setEnabled(!ocupado);
        }
        if (!ocupado) {
            boolean cola = comboMecanismo.getSelectedIndex() < 4;
            chkInterrupcion.setEnabled(cola);
            retardo.setEnabled(cola);
        }
        estado.setText(mensaje);
    }

    private void actualizarResultados() {
        modeloResumen.setRowCount(0);
        List<String[]> filas = gestor.compararResultados();
        for (String[] fila : filas) {
            modeloResumen.addRow(fila);
        }
        grafico.establecer(filas);

        modeloDetalle.setRowCount(0);
        for (ResultadoPrueba r : gestor.obtenerUltimosResultados()) {
            modeloDetalle.addRow(new Object[] {
                r.getIdSimulacion(), r.getMecanismo(), r.getRepeticion(),
                r.isPruebaCorrecta() ? "Correcta" : "Fallida",
                r.getTrabajosCompletados(), r.getTrabajosFallidos(),
                String.format(Locale.US, "%.2f", r.getTiempoTotal()), r.getError()});
        }
    }

    /** Lo que el gestor imprime por consola se muestra también en la pestaña Registro. */
    private void redirigirSalida() {
        PrintStream consola = System.out;
        OutputStream destino = new OutputStream() {
            private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();

            @Override public synchronized void write(int b) {
                buffer.write(b);
                if (b == '\n') {
                    vaciar();
                }
            }

            @Override public synchronized void flush() {
                vaciar();
            }

            private void vaciar() {
                String texto = buffer.toString(StandardCharsets.UTF_8);
                buffer.reset();
                if (!texto.isEmpty()) {
                    SwingUtilities.invokeLater(() -> {
                        log.append(texto);
                        log.setCaretPosition(log.getDocument().getLength());
                    });
                }
            }
        };
        System.setOut(new PrintStream(new OutputStream() {
            @Override public void write(int b) throws java.io.IOException {
                consola.write(b);
                destino.write(b);
            }

            @Override public void flush() throws java.io.IOException {
                consola.flush();
                destino.flush();
            }
        }, true, StandardCharsets.UTF_8));
    }

    // ---------- Gráfico de barras: tiempo total por mecanismo ----------

    private static class PanelGrafico extends JPanel {
        private final List<String> nombres = new ArrayList<>();
        private final List<Double> valores = new ArrayList<>();
        private static final Color[] COLORES = {
            new Color(0x2E7D9A), new Color(0xE08A2B), new Color(0x5B9E4D), new Color(0x8E5BB0)};

        PanelGrafico() {
            setBorder(BorderFactory.createTitledBorder("Tiempo total promedio (s) por mecanismo"));
            setPreferredSize(new Dimension(400, esc(220)));
        }

        void establecer(List<String[]> filas) {
            nombres.clear();
            valores.clear();
            for (String[] fila : filas) {
                nombres.add(fila[0]);
                try {
                    valores.add(Double.parseDouble(fila[3]));
                } catch (NumberFormatException e) {
                    valores.add(null); // "No comparable"
                }
            }
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (nombres.isEmpty()) {
                g.drawString("Ejecuta una prueba para ver la comparación.", 20, getHeight() / 2);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double max = valores.stream().filter(v -> v != null).mapToDouble(Double::doubleValue)
                    .max().orElse(1);
            if (max <= 0) {
                max = 1;
            }
            int izq = esc(30), der = esc(15), arriba = esc(25), abajo = esc(30);
            int ancho = getWidth() - izq - der;
            int alto = getHeight() - arriba - abajo;
            int n = nombres.size();
            int paso = ancho / n;
            int barra = Math.min(esc(70), paso * 2 / 3);
            g2.setColor(Color.GRAY);
            g2.setStroke(new BasicStroke(1f));
            g2.drawLine(izq, arriba + alto, izq + ancho, arriba + alto);
            for (int i = 0; i < n; i++) {
                int x = izq + i * paso + (paso - barra) / 2;
                Double v = valores.get(i);
                String etiqueta;
                if (v == null) {
                    etiqueta = "No comparable";
                    g2.setColor(Color.GRAY);
                    g2.drawString(etiqueta, x - 10, arriba + alto - 6);
                } else {
                    int h = (int) (alto * v / max);
                    g2.setColor(COLORES[i % COLORES.length]);
                    g2.fillRoundRect(x, arriba + alto - h, barra, h, 8, 8);
                    g2.setColor(getForeground());
                    etiqueta = String.format(Locale.US, "%.2f", v);
                    g2.drawString(etiqueta, x + (barra - g2.getFontMetrics().stringWidth(etiqueta)) / 2,
                            arriba + alto - h - 5);
                }
                g2.setColor(getForeground());
                String nombre = nombres.get(i);
                g2.drawString(nombre, x + (barra - g2.getFontMetrics().stringWidth(nombre)) / 2,
                        arriba + alto + esc(16));
            }
            g2.dispose();
        }
    }

    /**
     * Agranda todas las fuentes de la interfaz. Primero se resuelven todas (Nimbus las define
     * de forma diferida a partir de "defaultFont") y recién después se reemplazan, para no escalar dos veces.
     */
    private static void ampliarFuentes(float escala) {
        javax.swing.UIDefaults defaults = UIManager.getLookAndFeelDefaults();
        java.util.Map<Object, Font> resueltas = new java.util.HashMap<>();
        for (Object clave : new ArrayList<>(defaults.keySet())) {
            Font f = defaults.getFont(clave);
            if (f != null) {
                resueltas.put(clave, f);
            }
        }
        for (java.util.Map.Entry<Object, Font> e : resueltas.entrySet()) {
            Font f = e.getValue();
            UIManager.put(e.getKey(), new javax.swing.plaf.FontUIResource(f.deriveFont(f.getSize2D() * escala)));
        }
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception e) {
            // se usa el aspecto por defecto
        }
        ampliarFuentes(ESCALA);
        SwingUtilities.invokeLater(() -> new VentanaPrincipal().setVisible(true));
    }
}
