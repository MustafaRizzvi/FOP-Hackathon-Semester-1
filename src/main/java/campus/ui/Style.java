package campus.ui;

import java.awt.*;
import java.awt.event.*;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;

/** Palette, typography and the small set of widgets every screen shares. */
final class Style {
  private Style() {}

  static final Color BG = new Color(245, 245, 243),
      CARD = Color.WHITE,
      INK = new Color(30, 35, 41),
      MUTED = new Color(92, 99, 108),
      RULE = new Color(217, 219, 222),
      ACCENT = new Color(41, 87, 92),
      ACCENT_SOFT = new Color(226, 237, 237),
      BAD = new Color(153, 51, 43),
      BAD_SOFT = new Color(250, 236, 233),
      RAIL = new Color(236, 236, 233),
      DISABLED = new Color(150, 154, 159);
  static final String SANS =
      System.getProperty("os.name").startsWith("Windows") ? "Segoe UI" : Font.SANS_SERIF;

  static Font sans(int size, int style) {
    return new Font(SANS, style, size);
  }

  // ---------------------------------------------------------------- formatting

  /** "RM 1,234.50", or "−RM 1.00" for a negative amount. */
  static String rm(long sen) {
    String v =
        new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
            .format(BigDecimal.valueOf(Math.abs(sen), 2));
    return (sen < 0 ? "−RM " : "RM ") + v;
  }

  /** Like {@link #rm} but a positive amount carries a plus sign. */
  static String signed(long sen) {
    return sen > 0 ? "+" + rm(sen) : rm(sen);
  }

  static String date(LocalDate d) {
    return d.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH));
  }

  static String longDate(LocalDate d) {
    return d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM uuuu", Locale.ENGLISH));
  }

  static String month(YearMonth m) {
    return m.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH));
  }

  static String pretty(String value) {
    String lower = value.replace('_', ' ').strip().toLowerCase(Locale.ENGLISH);
    return lower.isEmpty()
        ? "Unknown"
        : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
  }

  /** "RICE,WRAP" becomes "Rice, Wrap". */
  static String names(String csv) {
    String[] words = csv.split(",");
    StringBuilder s = new StringBuilder();
    for (int i = 0; i < words.length; i++) {
      if (i > 0) s.append(", ");
      s.append(pretty(words[i]));
    }
    return s.toString();
  }

  // ---------------------------------------------------------------- install

  static void install() {
    try {
      UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    } catch (Exception ignored) {
    }
    Font base = sans(14, Font.PLAIN);
    for (String key :
        new String[] {
          "Label.font",
          "Button.font",
          "ComboBox.font",
          "CheckBox.font",
          "TextField.font",
          "TextArea.font",
          "ToggleButton.font",
          "Table.font",
          "TableHeader.font",
          "ToolTip.font",
          "List.font",
          "OptionPane.messageFont",
          "OptionPane.buttonFont"
        }) UIManager.put(key, base);
    UIManager.put("Panel.background", BG);
    UIManager.put("Label.foreground", INK);
    UIManager.put("ComboBox.background", Color.WHITE);
    UIManager.put("ComboBox.foreground", INK);
    UIManager.put("ComboBox.selectionBackground", ACCENT_SOFT);
    UIManager.put("ComboBox.selectionForeground", INK);
    UIManager.put("List.selectionBackground", ACCENT_SOFT);
    UIManager.put("List.selectionForeground", INK);
    UIManager.put("CheckBox.focus", ACCENT);
    UIManager.put("ScrollBar.thumb", new Color(200, 203, 206));
    UIManager.put("ScrollBar.thumbShadow", new Color(170, 174, 178));
    UIManager.put("ScrollBar.thumbHighlight", new Color(222, 224, 226));
    UIManager.put("ScrollBar.track", BG);
    UIManager.put("ScrollBar.width", 14);
    UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());
    UIManager.put("ToolTip.background", INK);
    UIManager.put("ToolTip.foreground", Color.WHITE);
    UIManager.put("ToolTip.border", new EmptyBorder(4, 8, 4, 8));
    ToolTipManager.sharedInstance().setInitialDelay(350);
  }

  // ---------------------------------------------------------------- layout helpers

  /** Vertical stack whose height never grows past its content. */
  static class Col extends JPanel {
    Col() {
      setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
      setOpaque(false);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    Col put(JComponent c) {
      c.setAlignmentX(Component.LEFT_ALIGNMENT);
      add(c);
      return this;
    }

    Col gap(int n) {
      add(Box.createVerticalStrut(n));
      return this;
    }
  }

  /** Equal-width columns whose height never grows past its content. */
  static final class Grid extends JPanel {
    Grid(int cols, int gap) {
      super(new GridLayout(0, cols, gap, gap));
      setOpaque(false);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }
  }

  static Col card() {
    Col c = new Col();
    c.setOpaque(true);
    c.setBackground(CARD);
    c.setBorder(new CompoundBorder(new LineBorder(RULE), new EmptyBorder(16, 18, 16, 18)));
    return c;
  }

  static Grid grid(int cols, int gap) {
    return new Grid(cols, gap);
  }

  /** Left-aligned row of buttons. */
  static JPanel buttons(Component... items) {
    JPanel p =
        new JPanel() {
          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }
        };
    p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
    p.setOpaque(false);
    for (int i = 0; i < items.length; i++) {
      if (i > 0) p.add(Box.createHorizontalStrut(8));
      p.add(items[i]);
    }
    p.add(Box.createHorizontalGlue());
    return p;
  }

  static void invalidateTree(Component c) {
    c.invalidate();
    if (c instanceof Container k) for (Component x : k.getComponents()) invalidateTree(x);
  }

  /** A vertically stacked page that follows the viewport width, so nothing scrolls sideways. */
  static final class Page extends JPanel implements Scrollable {
    private int laidOut;
    boolean startAtTop = true;
    private boolean placed;

    Page() {
      setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
      setOpaque(true);
      setBackground(BG);
    }

    Page put(JComponent c) {
      c.setAlignmentX(Component.LEFT_ALIGNMENT);
      add(c);
      return this;
    }

    Page gap(int n) {
      add(Box.createVerticalStrut(n));
      return this;
    }

    @Override
    public void doLayout() {
      super.doLayout();
      if (startAtTop && !placed && getWidth() > 0) {
        placed = true;
        Timer t = new Timer(200, e -> scrollRectToVisible(new Rectangle(0, 0, 1, 1)));
        t.setRepeats(false);
        t.start();
      }
      if (getWidth() != laidOut) {
        laidOut = getWidth();
        SwingUtilities.invokeLater(
            () -> {
              invalidateTree(this);
              revalidate();
              repaint();
            });
      }
    }

    public Dimension getPreferredScrollableViewportSize() {
      return getPreferredSize();
    }

    public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
      return 24;
    }

    public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
      return Math.max(48, (orientation == SwingConstants.VERTICAL ? r.height : r.width) - 48);
    }

    public boolean getScrollableTracksViewportWidth() {
      return true;
    }

    public boolean getScrollableTracksViewportHeight() {
      return false;
    }
  }

  static JScrollPane scroll(JComponent view) {
    JScrollPane s = new JScrollPane(view);
    s.setBorder(null);
    s.getViewport().setBackground(BG);
    s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    s.getVerticalScrollBar().setUnitIncrement(24);
    return s;
  }

  // ---------------------------------------------------------------- text

  static JLabel label(String text, int size, int weight, Color color) {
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
    l.setFont(sans(size, weight));
    return l;
  }

  static JLabel label(String text, int size, Color color) {
    return label(text, size, Font.PLAIN, color);
  }

  /** Wrapping, read-only text that sizes itself to the width it is given. */
  static final class Wrap extends JTextArea {
    Wrap(String text, int size, int weight, Color color) {
      super(text);
      setFont(sans(size, weight));
      setForeground(color);
      setEditable(false);
      setFocusable(false);
      setLineWrap(true);
      setWrapStyleWord(true);
      setOpaque(false);
      setBorder(null);
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    @Override
    public Dimension getPreferredSize() {
      int w = getWidth();
      if (w <= 0) {
        Container p = getParent();
        if (p != null && p.getWidth() > 0) {
          Insets in = p.getInsets();
          w = p.getWidth() - in.left - in.right;
        }
      }
      if (w <= 0) w = 360;
      if (getWidth() != w) setSize(w, Short.MAX_VALUE);
      Dimension d = super.getPreferredSize();
      return new Dimension(Math.min(d.width, 200), d.height);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }
  }

  static Wrap note(String text) {
    return new Wrap(text, 14, Font.PLAIN, MUTED);
  }

  static Wrap body(String text) {
    return new Wrap(text, 14, Font.PLAIN, INK);
  }

  static JLabel title(String text) {
    return label(text, 16, Font.BOLD, INK);
  }

  static JLabel caption(String text) {
    return label(text, 13, Font.BOLD, MUTED);
  }

  /** A labelled money or date figure for the top of a screen. */
  static Col metric(String name, String value, String detail, Color valueColor) {
    Col p = card();
    p.put(caption(name));
    p.gap(6);
    p.put(label(value, 26, Font.BOLD, valueColor));
    if (detail != null && !detail.isEmpty()) {
      p.gap(4);
      p.put(new Wrap(detail, 13, Font.PLAIN, MUTED));
    }
    return p;
  }

  // ---------------------------------------------------------------- inputs

  static final class Input extends JTextField {
    private boolean error;

    Input(String value) {
      super(value, 10);
      setFont(sans(15, Font.PLAIN));
      setForeground(INK);
      setCaretColor(INK);
      setSelectionColor(ACCENT);
      setSelectedTextColor(Color.WHITE);
      addFocusListener(
          new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
              restyle();
            }

            @Override
            public void focusLost(FocusEvent e) {
              restyle();
            }
          });
      restyle();
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    void setError(boolean e) {
      error = e;
      restyle();
    }

    private void restyle() {
      boolean strong = error || hasFocus();
      int t = strong ? 2 : 1;
      setBorder(
          new CompoundBorder(
              new LineBorder(error ? BAD : hasFocus() ? ACCENT : RULE, t),
              new EmptyBorder(8 - t, 11 - t, 8 - t, 11 - t)));
    }
  }

  /** Label above a control with a place for an inline error underneath. */
  static final class Field extends Col {
    final JComponent control;
    private final Wrap title;
    private final Wrap error = new Wrap("", 13, Font.PLAIN, BAD);

    Field(String name, JComponent control) {
      this.control = control;
      title = new Wrap(name, 13, Font.BOLD, MUTED);
      control.getAccessibleContext().setAccessibleName(name);
      error.setVisible(false);
      put(title);
      gap(5);
      put(control);
      gap(4);
      put(error);
    }

    void setTitle(String name) {
      title.setText(name);
      control.getAccessibleContext().setAccessibleName(name);
    }

    void fail(String message) {
      error.setText(message);
      error.setVisible(true);
      control.getAccessibleContext().setAccessibleDescription(message);
      if (control instanceof Input i) i.setError(true);
      title.setForeground(BAD);
      invalidateTree(this);
      revalidate();
    }

    void clear() {
      if (!error.isVisible()) return;
      error.setVisible(false);
      control.getAccessibleContext().setAccessibleDescription(null);
      if (control instanceof Input i) i.setError(false);
      title.setForeground(MUTED);
      invalidateTree(this);
      revalidate();
    }

    boolean failed() {
      return error.isVisible();
    }
  }

  static JCheckBox check(String text) {
    JCheckBox b = new JCheckBox(text);
    b.setOpaque(false);
    b.setFont(sans(14, Font.PLAIN));
    b.setForeground(INK);
    b.setFocusPainted(true);
    return b;
  }

  // ---------------------------------------------------------------- buttons

  enum Kind {
    PRIMARY,
    SECONDARY,
    LINK,
    NAV
  }

  static final class Btn extends JButton {
    final Kind kind;
    private boolean hover, current;

    Btn(String text, Kind kind, Runnable action) {
      super(text);
      this.kind = kind;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setRolloverEnabled(true);
      setFont(sans(14, kind == Kind.NAV ? Font.PLAIN : Font.BOLD));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      setHorizontalAlignment(kind == Kind.NAV ? LEFT : CENTER);
      getAccessibleContext().setAccessibleName(text);
      if (action != null) addActionListener(e -> action.run());
      addMouseListener(
          new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
              hover = true;
              repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
              hover = false;
              repaint();
            }
          });
    }

    void setCurrent(boolean on) {
      current = on;
      if (kind == Kind.NAV) setFont(sans(14, on ? Font.BOLD : Font.PLAIN));
      repaint();
    }

    @Override
    public void setText(String text) {
      super.setText(text);
      getAccessibleContext().setAccessibleName(text);
    }

    @Override
    public Dimension getPreferredSize() {
      int w = getFontMetrics(getFont()).stringWidth(getText());
      return switch (kind) {
        case PRIMARY, SECONDARY -> new Dimension(Math.max(76, w + 34), 38);
        case LINK -> new Dimension(w + 6, 26);
        case NAV -> new Dimension(w + 36, 42);
      };
    }

    @Override
    public Dimension getMinimumSize() {
      return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
      Dimension d = getPreferredSize();
      return kind == Kind.NAV ? new Dimension(Integer.MAX_VALUE, d.height) : d;
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      boolean on = isEnabled(), pressed = getModel().isPressed();
      Color bg = null, fg, border = null;
      switch (kind) {
        case PRIMARY -> {
          bg =
              !on
                  ? new Color(176, 191, 193)
                  : pressed ? ACCENT.darker() : hover ? new Color(52, 106, 112) : ACCENT;
          fg = Color.WHITE;
        }
        case SECONDARY -> {
          bg =
              !on
                  ? new Color(240, 240, 238)
                  : current
                      ? ACCENT_SOFT
                      : pressed ? new Color(214, 226, 226) : hover ? ACCENT_SOFT : Color.WHITE;
          fg = on ? INK : DISABLED;
          border = current && on ? ACCENT : RULE;
        }
        case NAV -> {
          bg = current ? ACCENT_SOFT : hover && on ? new Color(226, 226, 223) : null;
          fg = on ? INK : DISABLED;
        }
        default -> fg = on ? ACCENT : MUTED;
      }
      if (bg != null) {
        g.setColor(bg);
        g.fillRoundRect(0, 0, w, h, 10, 10);
      }
      if (border != null) {
        g.setColor(border);
        g.drawRoundRect(0, 0, w - 1, h - 1, 10, 10);
      }
      if (kind == Kind.NAV && current) {
        g.setColor(ACCENT);
        g.fillRoundRect(0, 9, 4, h - 18, 3, 3);
      }
      g.setFont(getFont());
      FontMetrics fm = g.getFontMetrics();
      String t = getText();
      int tw = fm.stringWidth(t);
      int tx = kind == Kind.NAV ? 18 : (w - tw) / 2;
      int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
      g.setColor(fg);
      g.drawString(t, tx, ty);
      if (kind == Kind.LINK && on) g.drawLine(tx, ty + 2, tx + tw, ty + 2);
      if (isFocusOwner()) {
        g.setStroke(new BasicStroke(2f));
        g.setColor(INK);
        g.drawRoundRect(1, 1, w - 3, h - 3, 9, 9);
        if (kind == Kind.PRIMARY) {
          g.setStroke(new BasicStroke(1f));
          g.setColor(Color.WHITE);
          g.drawRoundRect(3, 3, w - 7, h - 7, 6, 6);
        }
      }
      g.dispose();
    }
  }

  static Btn primary(String text, Runnable action) {
    return new Btn(text, Kind.PRIMARY, action);
  }

  static Btn secondary(String text, Runnable action) {
    return new Btn(text, Kind.SECONDARY, action);
  }

  static Btn link(String text, Runnable action) {
    return new Btn(text, Kind.LINK, action);
  }

  /** One calendar day. */
  static final class DayBtn extends JToggleButton {
    private final boolean today;

    DayBtn(int day, boolean today) {
      super("" + day);
      this.today = today;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setFont(sans(14, Font.PLAIN));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(38, 36);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      boolean on = isEnabled(), sel = isSelected();
      g.setColor(sel ? ACCENT : on ? Color.WHITE : BG);
      g.fillRoundRect(0, 0, w, h, 8, 8);
      if (on) {
        g.setColor(sel ? ACCENT : RULE);
        g.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
      }
      g.setFont(getFont());
      FontMetrics fm = g.getFontMetrics();
      g.setColor(sel ? Color.WHITE : on ? INK : DISABLED);
      g.drawString(
          getText(), (w - fm.stringWidth(getText())) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
      if (today) {
        g.setColor(sel ? Color.WHITE : ACCENT);
        g.fillRect(w / 2 - 6, h - 6, 12, 2);
      }
      if (isFocusOwner()) {
        g.setStroke(new BasicStroke(2f));
        g.setColor(INK);
        g.drawRoundRect(1, 1, w - 3, h - 3, 7, 7);
      }
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- banner

  /** Inline message with an accent bar. Hidden until it has something to say. */
  static final class Banner extends JPanel {
    private final Wrap text;
    private final boolean bad;
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

    Banner(boolean bad) {
      super(new BorderLayout(12, 0));
      this.bad = bad;
      setOpaque(true);
      setBackground(bad ? BAD_SOFT : ACCENT_SOFT);
      setBorder(
          new CompoundBorder(
              new MatteBorder(0, 4, 0, 0, bad ? BAD : ACCENT), new EmptyBorder(11, 14, 11, 14)));
      text = new Wrap("", 14, Font.PLAIN, INK);
      add(text);
      actions.setOpaque(false);
      actions.setVisible(false);
      add(actions, BorderLayout.EAST);
      setAlignmentX(Component.LEFT_ALIGNMENT);
      setVisible(false);
    }

    Banner(boolean bad, String message, Component... buttons) {
      this(bad);
      show(message);
      for (Component b : buttons) actions.add(b);
      actions.setVisible(buttons.length > 0);
    }

    void show(String message) {
      text.setText(message);
      getAccessibleContext().setAccessibleName(message);
      getAccessibleContext().setAccessibleDescription(bad ? "Error" : "Notice");
      setVisible(true);
      invalidateTree(this);
      revalidate();
    }

    void hideMessage() {
      if (!isVisible()) return;
      setVisible(false);
      revalidate();
    }

    String message() {
      return isVisible() ? text.getText() : "";
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }
  }

  // ---------------------------------------------------------------- table

  static JTable table(TableModel model) {
    JTable t =
        new JTable(model) {
          @Override
          public Dimension getPreferredScrollableViewportSize() {
            return new Dimension(getPreferredSize().width, getPreferredSize().height);
          }
        };
    t.setRowHeight(36);
    t.setShowVerticalLines(false);
    t.setShowHorizontalLines(true);
    t.setGridColor(RULE);
    t.setIntercellSpacing(new Dimension(0, 1));
    t.setFont(sans(14, Font.PLAIN));
    t.setForeground(INK);
    t.setBackground(CARD);
    t.setSelectionBackground(ACCENT_SOFT);
    t.setSelectionForeground(INK);
    t.setFillsViewportHeight(true);
    t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    t.getTableHeader().setReorderingAllowed(false);
    t.getTableHeader().setResizingAllowed(false);
    DefaultTableCellRenderer head =
        new DefaultTableCellRenderer() {
          @Override
          public Component getTableCellRendererComponent(
              JTable table, Object v, boolean sel, boolean foc, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(table, v, false, false, row, col);
            l.setFont(sans(13, Font.BOLD));
            l.setForeground(MUTED);
            l.setBackground(BG);
            l.setBorder(
                new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, RULE), new EmptyBorder(0, 10, 0, 10)));
            l.setHorizontalAlignment(
                table.getColumnModel().getColumn(col).getCellRenderer() instanceof Right
                    ? SwingConstants.RIGHT
                    : SwingConstants.LEFT);
            return l;
          }
        };
    t.getTableHeader().setDefaultRenderer(head);
    t.getTableHeader().setPreferredSize(new Dimension(10, 34));
    DefaultTableCellRenderer cell = new Left();
    t.setDefaultRenderer(Object.class, cell);
    // Tab leaves the table instead of walking cell by cell.
    Action next =
        new AbstractAction() {
          public void actionPerformed(ActionEvent e) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().focusNextComponent(t);
          }
        };
    Action prev =
        new AbstractAction() {
          public void actionPerformed(ActionEvent e) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().focusPreviousComponent(t);
          }
        };
    t.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("TAB"), "tabOut");
    t.getInputMap(JComponent.WHEN_FOCUSED)
        .put(KeyStroke.getKeyStroke("shift TAB"), "shiftTabOut");
    t.getActionMap().put("tabOut", next);
    t.getActionMap().put("shiftTabOut", prev);
    return t;
  }

  static class Left extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object v, boolean sel, boolean foc, int row, int col) {
      JLabel l = (JLabel) super.getTableCellRendererComponent(table, v, sel, false, row, col);
      l.setBorder(new EmptyBorder(0, 10, 0, 10));
      l.setHorizontalAlignment(SwingConstants.LEFT);
      return l;
    }
  }

  static final class Right extends Left {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object v, boolean sel, boolean foc, int row, int col) {
      JLabel l = (JLabel) super.getTableCellRendererComponent(table, v, sel, foc, row, col);
      l.setHorizontalAlignment(SwingConstants.RIGHT);
      return l;
    }
  }

  /** Marks the table's own height so it sits in a page without an inner scroll bar. */
  static JComponent tableBlock(JTable t) {
    JPanel p = new JPanel(new BorderLayout());
    p.setOpaque(false);
    p.setBorder(new LineBorder(RULE));
    p.add(t.getTableHeader(), BorderLayout.NORTH);
    p.add(t);
    p.setAlignmentX(Component.LEFT_ALIGNMENT);
    return new JPanel(new BorderLayout()) {
      {
        setOpaque(false);
        add(p);
        setAlignmentX(Component.LEFT_ALIGNMENT);
      }

      @Override
      public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
      }
    };
  }
}
