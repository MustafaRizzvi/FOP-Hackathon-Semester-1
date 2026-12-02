package campus.ui;

import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.*;

final class Style {
  static final Color PAPER = new Color(247, 247, 242),
      WHITE = Color.WHITE,
      INK = new Color(34, 48, 45),
      MUTED = new Color(81, 98, 91),
      RULE = new Color(209, 216, 207),
      PINE = new Color(40, 78, 65),
      RAIL = new Color(33, 51, 46),
      PALE = new Color(230, 237, 227),
      BAD = new Color(143, 61, 47);
  static final String SANS =
      System.getProperty("os.name").startsWith("Windows") ? "Segoe UI" : Font.SANS_SERIF;

  static Font sans(int size, int weight) {
    return new Font(SANS, weight, size);
  }

  static Font serif(int size) {
    return new Font("Serif", Font.PLAIN, size);
  }

  static String date(LocalDate d) {
    return d.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH));
  }

  static String month(YearMonth d) {
    return d.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
  }

  static String pretty(String value) {
    String lower = value.replace('_', ' ').toLowerCase(Locale.ENGLISH);
    return lower.isEmpty()
        ? "Unknown"
        : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
  }

  static void install() {
    try {
      UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    } catch (Exception ignored) {
    }
    for (String key :
        new String[] {
          "Label.font",
          "Button.font",
          "ComboBox.font",
          "CheckBox.font",
          "TextField.font",
          "TextArea.font",
          "OptionPane.messageFont",
          "ToggleButton.font",
          "Table.font"
        }) UIManager.put(key, sans(14, Font.PLAIN));
    UIManager.put("Panel.background", PAPER);
    UIManager.put("OptionPane.background", PAPER);
    UIManager.put("ComboBox.background", WHITE);
    UIManager.put("ComboBox.selectionBackground", PINE);
    UIManager.put("ComboBox.selectionForeground", WHITE);
    UIManager.put("Button.focus", PINE);
    UIManager.put("ToggleButton.focus", PINE);
  }

  static JPanel panel(LayoutManager layout) {
    JPanel p = new JPanel(layout);
    p.setOpaque(false);
    return p;
  }

  static JPanel column() {
    JPanel p = panel(null);
    p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
    return p;
  }

  static JPanel card() {
    JPanel p = column();
    p.setOpaque(true);
    p.setBackground(WHITE);
    p.setBorder(
        new CompoundBorder(
            new LineBorder(RULE),
            new EmptyBorder(18, 20, 18, 20)));
    return p;
  }

  static void add(JPanel parent, JComponent child) {
    child.setAlignmentX(Component.LEFT_ALIGNMENT);
    parent.add(child);
  }

  static void gap(JPanel p, int n) {
    p.add(Box.createVerticalStrut(n));
  }

  static JLabel label(String text, int size, Color color) {
    JLabel l =
        new JLabel() {
          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }
        };
    l.putClientProperty("html.disable", Boolean.TRUE);
    l.setText(text);
    l.setForeground(color);
    l.setFont(sans(size, Font.PLAIN));
    return l;
  }

  static JLabel heading(String title) {
    JLabel l = label(title, 26, INK);
    l.setFont(serif(30));
    return l;
  }

  static JTextArea note(String text) {
    JTextArea a = new JTextArea(text);
    a.setEditable(false);
    a.setFocusable(false);
    a.setLineWrap(true);
    a.setWrapStyleWord(true);
    a.setOpaque(false);
    a.setFont(sans(14, Font.PLAIN));
    a.setForeground(MUTED);
    a.setBorder(null);
    return a;
  }

  static JTextField input(String value) {
    JTextField t = new JTextField(value, 10);
    t.setFont(sans(16, Font.PLAIN));
    t.setForeground(INK);
    t.setBorder(new CompoundBorder(new LineBorder(RULE), new EmptyBorder(10, 12, 10, 12)));
    return t;
  }

  static JPanel field(String title, JComponent control) {
    JPanel p = panel(new BorderLayout(0, 5));
    JLabel l = label(title, 13, MUTED);
    l.setLabelFor(control);
    control.getAccessibleContext().setAccessibleName(title);
    p.add(l, BorderLayout.NORTH);
    p.add(control);
    return p;
  }

  static JButton button(String title, boolean primary, Runnable action) {
    JButton b = new JButton(title);
    b.setFont(sans(14, Font.BOLD));
    b.setFocusPainted(true);
    b.setOpaque(true);
    b.setContentAreaFilled(true);
    b.setBackground(primary ? PINE : WHITE);
    b.setForeground(primary ? WHITE : INK);
    b.setBorder(
        new CompoundBorder(new LineBorder(primary ? PINE : RULE), new EmptyBorder(10, 18, 10, 18)));
    b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    b.setToolTipText(title);
    b.addActionListener(e -> action.run());
    return b;
  }

  static JPanel row(Component... contents) {
    JPanel p = panel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    for (Component c : contents) p.add(c);
    return p;
  }

  static JPanel grid(int cols, int gap) {
    return panel(new GridLayout(0, cols, gap, gap));
  }

  static JPanel metric(String name, String value) {
    JPanel p = card();
    add(p, label(name, 13, MUTED));
    gap(p, 4);
    JLabel n = label(value, 24, INK);
    n.setFont(serif(26));
    add(p, n);
    return p;
  }

  static String lines(String... lines) {
    return String.join("\n", lines);
  }

  static JScrollPane scroll(Component c) {
    JScrollPane s = new JScrollPane(c);
    s.setBorder(null);
    s.getViewport().setBackground(PAPER);
    s.getVerticalScrollBar().setUnitIncrement(18);
    return s;
  }

  static void mark(JComponent c) {
    if (c == null) return;
    Border previous = c.getBorder();
    c.setBorder(new CompoundBorder(new LineBorder(BAD, 2), previous));
    c.requestFocusInWindow();
    c.scrollRectToVisible(c.getVisibleRect());
    Timer t = new Timer(4500, e -> c.setBorder(previous));
    t.setRepeats(false);
    t.start();
  }
}
