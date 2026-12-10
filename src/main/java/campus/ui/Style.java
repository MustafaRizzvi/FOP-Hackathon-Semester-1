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

  static final Color BG = Theme.CANVAS,
      CARD = Theme.SURFACE,
      INK = Theme.TEXT,
      MUTED = Theme.MUTED,
      RULE = Theme.BORDER,
      ACCENT = Theme.ICE_TEXT,
      ACCENT_SOFT = Theme.SUBTLE,
      BAD = Theme.BAD_FG,
      BAD_SOFT = Theme.BAD_BG,
      RAIL = Theme.SURFACE,
      DISABLED = Theme.DISABLED;
  static final String SANS =
      System.getProperty("os.name").startsWith("Windows") ? "Segoe UI" : Font.SANS_SERIF;

  /** Weight flag for {@link #sans}: medium (500). Font.BOLD gives semibold (600). */
  static final int MEDIUM = 8;
  /** Weight flag for {@link #sans}: bold (700), used for large figures. */
  static final int HEAVY = 16;

  private static final Font[] INTER = new Font[4];
  private static final java.util.Map<Long, Font> FONTS = new java.util.concurrent.ConcurrentHashMap<>();

  static {
    String[] files = {"Inter-Regular.ttf", "Inter-Medium.ttf", "Inter-SemiBold.ttf", "Inter-Bold.ttf"};
    for (int i = 0; i < files.length; i++) {
      try (var in = Style.class.getResourceAsStream("fonts/" + files[i])) {
        if (in != null) INTER[i] = Font.createFont(Font.TRUETYPE_FONT, in);
      } catch (Exception ignored) {
        INTER[i] = null;
      }
    }
  }

  /** The interface face: bundled Inter when available, else the platform sans. */
  static Font sans(int size, int style) {
    int weight = (style & HEAVY) != 0 ? 3 : (style & Font.BOLD) != 0 ? 2 : (style & MEDIUM) != 0 ? 1 : 0;
    return FONTS.computeIfAbsent(
        ((long) size << 8) | weight,
        k -> {
          Font base = INTER[weight];
          if (base == null) base = INTER[0];
          if (base == null) return new Font(SANS, weight >= 2 ? Font.BOLD : Font.PLAIN, size);
          return base.deriveFont(Font.PLAIN, (float) size);
        });
  }

  /** Width bands for responsive layout. */
  static final int PHONE = 640, TABLET = 1000;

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
    System.setProperty("awt.useSystemAAFontSettings", "on");
    System.setProperty("swing.aatext", "true");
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
    UIManager.put("ComboBox.background", CARD);
    UIManager.put("ComboBox.foreground", INK);
    UIManager.put("ComboBox.selectionBackground", ACCENT_SOFT);
    UIManager.put("ComboBox.selectionForeground", INK);
    UIManager.put("ComboBox.buttonBackground", CARD);
    UIManager.put("ComboBox.buttonShadow", RULE);
    UIManager.put("ComboBox.buttonDarkShadow", MUTED);
    UIManager.put("ComboBox.buttonHighlight", CARD);
    UIManager.put("List.selectionBackground", ACCENT_SOFT);
    UIManager.put("List.selectionForeground", INK);
    UIManager.put("CheckBox.focus", Theme.PRIMARY);
    UIManager.put("ScrollBar.thumb", new Color(0xD4, 0xD4, 0xD8));
    UIManager.put("ScrollBar.thumbShadow", new Color(0xA1, 0xA1, 0xAA));
    UIManager.put("ScrollBar.thumbHighlight", new Color(0xE4, 0xE4, 0xE7));
    UIManager.put("ScrollBar.track", BG);
    UIManager.put("ScrollBar.width", 14);
    UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());
    UIManager.put("PopupMenu.background", CARD);
    UIManager.put("PopupMenu.border", new CompoundBorder(new LineBorder(Theme.OUTLINE, 1), new EmptyBorder(6, 6, 6, 6)));
    UIManager.put("MenuItem.background", CARD);
    UIManager.put("MenuItem.foreground", INK);
    UIManager.put("MenuItem.selectionBackground", Theme.SUBTLE);
    UIManager.put("MenuItem.selectionForeground", INK);
    UIManager.put("MenuItem.border", new EmptyBorder(9, 14, 9, 14));
    UIManager.put("MenuItem.font", sans(14, Font.PLAIN));
    UIManager.put("MenuItem.disabledForeground", MUTED);
    UIManager.put("ToolTip.background", INK);
    UIManager.put("ToolTip.foreground", Color.WHITE);
    UIManager.put("ToolTip.border", new EmptyBorder(6, 10, 6, 10));
    UIManager.put("ToolTip.font", sans(13, Font.PLAIN));
    UIManager.put("Spinner.font", sans(14, Font.PLAIN));
    UIManager.put("FormattedTextField.font", sans(14, Font.PLAIN));
    UIManager.put("TextArea.font", sans(15, Font.PLAIN));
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

  /** A rounded border with a fractional stroke, used by inputs. */
  static final class RoundBorder extends javax.swing.border.AbstractBorder {
    private final Color color;
    private final int radius;
    private final float thick;
    private final Insets pad;

    RoundBorder(Color color, int radius, float thick, Insets pad) {
      this.color = color;
      this.radius = radius;
      this.thick = thick;
      this.pad = pad;
    }

    @Override
    public void paintBorder(Component c, Graphics gr, int x, int y, int w, int h) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setColor(color);
      g.setStroke(new BasicStroke(thick));
      float o = thick / 2f;
      g.draw(new java.awt.geom.RoundRectangle2D.Float(x + o, y + o, w - thick, h - thick, radius, radius));
      g.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) {
      int t = (int) Math.ceil(thick);
      return new Insets(pad.top + t, pad.left + t, pad.bottom + t, pad.right + t);
    }
  }

  /** Space a floating card reserves around its body for the soft shadow. */
  static final int LIFT = 3;

  /**
   * White rounded card with a one pixel border. A floating card paints a soft multi-layer shadow
   * inside its own bounds, so nothing outside it is ever clipped. A flat card has none.
   */
  static class Card extends Col {
    private final Color fill, line;
    private final boolean floating;
    private final int arc;

    Card(Color fill, Color line, int padV, int padH) {
      this(fill, line, padV, padH, false);
    }

    Card(Color fill, Color line, int padV, int padH, boolean floating) {
      this.fill = fill;
      this.line = line;
      this.floating = floating;
      this.arc = 20;
      setOpaque(false);
      int m = floating ? LIFT : 1;
      setBorder(new EmptyBorder(padV + m, padH + m, padV + m + (floating ? 2 : 0), padH + m));
    }

    /** The rounded body, inside the shadow margin. */
    final Rectangle body() {
      int m = floating ? LIFT : 1;
      return new Rectangle(m, m, getWidth() - 2 * m, getHeight() - 2 * m - (floating ? 2 : 0));
    }

    void paintBody(Graphics2D g, Rectangle r) {
      g.setColor(fill);
      g.fillRoundRect(r.x, r.y, r.width - 1, r.height - 1, arc, arc);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      Rectangle r = body();
      if (floating) {
        g.setColor(new Color(16, 24, 40, 8));
        g.fillRoundRect(r.x - 1, r.y, r.width + 1, r.height + 2, arc + 2, arc + 2);
        g.setColor(new Color(16, 24, 40, 10));
        g.fillRoundRect(r.x, r.y + 1, r.width - 1, r.height, arc, arc);
      }
      paintBody(g, r);
      g.setColor(line);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, arc, arc);
      g.dispose();
      super.paintComponent(gr);
    }
  }

  /** Paints the featured card: white with a soft mint glow rising from the lower right. */
  static void paintHero(Graphics2D g, Rectangle r) {
    Shape clip = new java.awt.geom.RoundRectangle2D.Float(r.x, r.y, r.width - 1, r.height - 1, 20, 20);
    Shape old = g.getClip();
    g.clip(clip);
    g.setColor(CARD);
    g.fill(clip);
    Color m = Theme.MINT;
    float cx = r.x + r.width * 0.78f, cy = r.y + r.height * 1.05f;
    float rad = Math.max(r.width * 0.75f, r.height * 1.6f);
    g.setPaint(
        new RadialGradientPaint(
            cx, cy, rad,
            new float[] {0f, 0.45f, 1f},
            new Color[] {
              new Color(m.getRed(), m.getGreen(), m.getBlue(), 235),
              new Color(m.getRed(), m.getGreen(), m.getBlue(), 120),
              new Color(m.getRed(), m.getGreen(), m.getBlue(), 0)
            }));
    g.fill(clip);
    g.setClip(old);
  }

  /** The headline card. Its layout is up to the caller. */
  static class HeroCard extends Card {
    HeroCard(int padV, int padH) {
      super(CARD, RULE, padV, padH, true);
    }

    @Override
    void paintBody(Graphics2D g, Rectangle r) {
      paintHero(g, r);
    }
  }

  static Col card() {
    return new Card(CARD, RULE, 18, 20, true);
  }

  static Col hero() {
    return new HeroCard(20, 24);
  }

  static Grid grid(int cols, int gap) {
    return new Grid(cols, gap);
  }

  /**
   * Columns chosen from the width the grid is given: as many as fit at the minimum column width,
   * up to {@code maxCols}. Cells share the height of the tallest one.
   */
  static Grid adaptiveGrid(int maxCols, int minCol, int gap) {
    Grid g = new Grid(maxCols, gap);
    g.setLayout(
        new LayoutManager() {
          private int cols(int width) {
            if (width <= 0) {
              Container parent = g.getParent();
              width = parent == null ? 0 : parent.getWidth() - parent.getInsets().left - parent.getInsets().right;
              if (width <= 0) return maxCols;
            }
            int fit = Math.max(1, (width + gap) / (minCol + gap));
            fit = Math.min(maxCols, fit);
            // Avoid a lonely orphan: 4 items in 3 columns read better as 2 by 2.
            int n = g.getComponentCount();
            if (n > fit && fit > 1 && n % fit != 0 && n % (fit - 1) == 0) fit--;
            return fit;
          }

          private int last = -1;

          public void addLayoutComponent(String n, Component c) {}

          public void removeLayoutComponent(Component c) {}

          private int[] rowHeights(Container p, int c) {
            int n = p.getComponentCount();
            int[] rows = new int[(n + c - 1) / c];
            for (int i = 0; i < n; i++) rows[i / c] = Math.max(rows[i / c], p.getComponent(i).getPreferredSize().height);
            return rows;
          }

          public Dimension preferredLayoutSize(Container p) {
            int c = cols(p.getWidth()), w = 0;
            for (Component k : p.getComponents()) w = Math.max(w, k.getPreferredSize().width);
            int[] rows = rowHeights(p, c);
            int h = 0;
            for (int r : rows) h += r;
            return new Dimension(w * c + gap * (c - 1), rows.length == 0 ? 0 : h + gap * (rows.length - 1));
          }

          public Dimension minimumLayoutSize(Container p) {
            return new Dimension(0, preferredLayoutSize(p).height);
          }

          public void layoutContainer(Container p) {
            int n = p.getComponentCount(), c = cols(p.getWidth());
            if (c != last) {
              boolean first = last < 0;
              last = c;
              if (!first) SwingUtilities.invokeLater(() -> { invalidateTree(p); p.revalidate(); });
            }
            int[] rows = rowHeights(p, c);
            int cw = (p.getWidth() - gap * (c - 1)) / c;
            int y = 0;
            for (int r = 0; r < rows.length; r++) {
              for (int i = r * c; i < Math.min(n, r * c + c); i++)
                p.getComponent(i).setBounds((i % c) * (cw + gap), y, cw, rows[r]);
              y += rows[r] + gap;
            }
          }
        });
    return g;
  }

  /** Left-aligned row of buttons. */
  static JPanel buttons(Component... items) {
    JPanel p =
        new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 8)) {
          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }
        };
    p.setOpaque(false);
    p.setBorder(new EmptyBorder(-8, -8, -8, 0));
    p.setAlignmentX(Component.LEFT_ALIGNMENT);
    for (Component c : items) p.add(c);
    return p;
  }

  /** Set when a wrapping component had to guess its width, so the page lays out once more. */
  static volatile boolean measuredBlind;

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

    /** Largest width the content column grows to; wider windows centre it. */
    int maxContent = 1240;

    /** Side padding follows the width: 16 on phones, 24 on tablets, 32 on laptops. */
    @Override
    public Insets getInsets() {
      Insets in = super.getInsets();
      if (!(getBorder() instanceof EmptyBorder) || in.left < 16) return in;
      int w = getWidth();
      int side = w <= 0 ? in.left : w < PHONE ? 16 : w < TABLET ? 24 : 32;
      if (w > maxContent + 2 * side) side = (w - maxContent) / 2;
      return new Insets(in.top, side, in.bottom, side);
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
      if (getWidth() != laidOut || measuredBlind) {
        measuredBlind = false;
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

  /** A thin rounded scrollbar thumb with no arrow buttons. */
  static final class SlimBar extends javax.swing.plaf.basic.BasicScrollBarUI {
    private static JButton none() {
      JButton b = new JButton();
      Dimension z = new Dimension(0, 0);
      b.setPreferredSize(z);
      b.setMinimumSize(z);
      b.setMaximumSize(z);
      b.setFocusable(false);
      return b;
    }

    @Override
    protected JButton createDecreaseButton(int orientation) {
      return none();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
      return none();
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle r) {}

    @Override
    protected void paintThumb(Graphics gr, JComponent c, Rectangle r) {
      if (r.isEmpty() || !scrollbar.isEnabled()) return;
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(isDragging ? Theme.DISABLED : isThumbRollover() ? Theme.OUTLINE : new Color(0xDB, 0xE2, 0xEA));
      boolean vertical = scrollbar.getOrientation() == Adjustable.VERTICAL;
      int w = 8;
      if (vertical) g.fillRoundRect(r.x + (r.width - w) / 2, r.y + 2, w, r.height - 4, w, w);
      else g.fillRoundRect(r.x + 2, r.y + (r.height - w) / 2, r.width - 4, w, w, w);
      g.dispose();
    }

    @Override
    public Dimension getPreferredSize(JComponent c) {
      return new Dimension(12, 12);
    }
  }

  static JScrollPane scroll(JComponent view) {
    JScrollPane s = new JScrollPane(view);
    s.setBorder(null);
    s.getViewport().setBackground(BG);
    s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    s.getVerticalScrollBar().setUnitIncrement(24);
    s.getVerticalScrollBar().setUI(new SlimBar());
    s.getVerticalScrollBar().setOpaque(false);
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
      if (w <= 0) {
        w = 360;
        measuredBlind = true;
      }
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
    return label(text, 15, Font.BOLD, INK);
  }

  /** Small tracked, upper-case label that sits above a figure. */
  static JLabel caption(String text) {
    return new Eyebrow(text);
  }

  /** An 11px bold label drawn upper-case with wide tracking. Its text stays as given. */
  static final class Eyebrow extends JLabel {
    private static final float TRACK = 0.6f;

    Eyebrow(String text) {
      super(text);
      putClientProperty("html.disable", Boolean.TRUE);
      setFont(sans(11, Font.BOLD));
      setForeground(MUTED);
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    private float width(FontMetrics fm) {
      String t = getText().toUpperCase(Locale.ENGLISH);
      float w = 0;
      for (int i = 0; i < t.length(); i++) w += fm.charWidth(t.charAt(i)) + (i < t.length() - 1 ? TRACK : 0);
      return w;
    }

    @Override
    public Dimension getPreferredSize() {
      FontMetrics fm = getFontMetrics(getFont());
      Insets in = getInsets();
      return new Dimension((int) Math.ceil(width(fm)) + 1 + in.left + in.right, fm.getHeight() + 4 + in.top + in.bottom);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setFont(getFont());
      g.setColor(isEnabled() ? getForeground() : DISABLED);
      FontMetrics fm = g.getFontMetrics();
      String t = getText().toUpperCase(Locale.ENGLISH);
      Insets in = getInsets();
      float x = in.left;
      int y = in.top + (getHeight() - in.top - in.bottom - fm.getHeight()) / 2 + fm.getAscent();
      for (int i = 0; i < t.length(); i++) {
        g.drawString(String.valueOf(t.charAt(i)), x, y);
        x += fm.charWidth(t.charAt(i)) + TRACK;
      }
      g.dispose();
    }
  }

  /** A labelled money or date figure for the top of a screen. */
  static Col metric(String name, String value, String detail, Color valueColor) {
    Col p = new Card(CARD, RULE, 16, 18, true);
    p.put(label(name, 14, MEDIUM, Theme.TAB_TEXT));
    p.gap(10);
    JComponent v = Charts.Figure.money(value, 30, valueColor);
    v.setName("metric.value");
    p.put(v);
    if (detail != null && !detail.isEmpty()) {
      p.gap(4);
      p.put(new Wrap(detail, 13, Font.PLAIN, MUTED));
    }
    return p;
  }

  // ---------------------------------------------------------------- inputs

  /** Anything that can show an error outline. */
  interface Flag {
    void setError(boolean on);
  }

  private static Border inputBorder(boolean error, boolean focus) {
    boolean strong = error || focus;
    float t = strong ? 1.5f : 1f;
    int pad = 10 - (int) Math.ceil(t);
    return new RoundBorder(error ? BAD : focus ? Theme.RING : Theme.OUTLINE, 10, t, new Insets(pad, 13 - (int) Math.ceil(t), pad, 13 - (int) Math.ceil(t)));
  }

  private static void paintInputBackground(Graphics gr, JComponent c) {
    Graphics2D g = (Graphics2D) gr.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(c.isEnabled() ? CARD : ACCENT_SOFT);
    g.fill(inset(c.getWidth(), c.getHeight(), 10));
    g.dispose();
  }

  static final class Input extends JTextField implements Flag {
    private boolean error;

    Input(String value) {
      super(value, 10);
      setOpaque(false);
      setFont(sans(15, Font.PLAIN));
      setForeground(INK);
      setCaretColor(INK);
      setSelectionColor(Theme.MINT);
      setSelectedTextColor(INK);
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
    protected void paintComponent(Graphics g) {
      paintInputBackground(g, this);
      super.paintComponent(g);
      Object hint = getClientProperty("placeholder");
      if (hint != null && getText().isEmpty()) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setColor(Theme.DISABLED);
        g2.setFont(getFont());
        Insets in = getInsets();
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(hint.toString(), in.left, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        g2.dispose();
      }
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    public void setError(boolean e) {
      error = e;
      restyle();
    }

    private void restyle() {
      setBorder(inputBorder(error, hasFocus()));
    }
  }

  /** Pads list rows and the shown value, and maps each item to its display text. */
  static final class ComboRenderer extends DefaultListCellRenderer {
    private final java.util.function.Function<Object, String> text;

    ComboRenderer(java.util.function.Function<Object, String> text) {
      this.text = text;
    }

    @Override
    public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
      JLabel c = (JLabel) super.getListCellRendererComponent(l, v == null ? "" : text.apply(v), i, false, false);
      c.setBorder(new EmptyBorder(8, 13, 8, 13));
      c.setOpaque(true);
      c.setBackground(i >= 0 && sel ? Theme.SUBTLE : CARD);
      c.setForeground(INK);
      c.setFont(sans(15, Font.PLAIN));
      return c;
    }
  }

  private static final class Chevron extends JButton {
    Chevron() {
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setFocusable(false);
      setOpaque(false);
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(34, 36);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(MUTED);
      g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      int cx = getWidth() / 2 - 2, cy = getHeight() / 2;
      g.drawLine(cx - 4, cy - 2, cx, cy + 2);
      g.drawLine(cx, cy + 2, cx + 4, cy - 2);
      g.dispose();
    }
  }

  /** A rounded 38px dropdown that matches the text inputs. */
  private static final class SlateComboUI extends javax.swing.plaf.basic.BasicComboBoxUI {
    @Override
    protected JButton createArrowButton() {
      return new Chevron();
    }

    @Override
    public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {}

    @Override
    public void paint(Graphics gr, JComponent c) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(c.isEnabled() ? CARD : ACCENT_SOFT);
      g.fill(inset(c.getWidth(), c.getHeight(), 10));
      g.dispose();
      super.paint(gr, c);
      Graphics2D g2 = (Graphics2D) gr.create();
      g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      Component fo = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
      boolean focus = fo != null && SwingUtilities.isDescendingFrom(fo, c);
      g2.setColor(focus ? Theme.RING : Theme.OUTLINE);
      g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g2.setStroke(new BasicStroke(focus ? 1.5f : 1f));
      g2.draw(inset(c.getWidth(), c.getHeight(), 10));
      g2.dispose();
    }

    @Override
    protected javax.swing.plaf.basic.ComboPopup createPopup() {
      javax.swing.plaf.basic.BasicComboPopup p = new javax.swing.plaf.basic.BasicComboPopup(comboBox);
      p.setBorder(new LineBorder(Theme.OUTLINE, 1));
      return p;
    }

    @Override
    public Dimension getPreferredSize(JComponent c) {
      Dimension d = super.getPreferredSize(c);
      return new Dimension(d.width, 38);
    }
  }

  static <T> JComboBox<T> combo(JComboBox<T> c) {
    c.setUI(new SlateComboUI());
    c.setOpaque(false);
    c.setBorder(new EmptyBorder(0, 0, 0, 0));
    c.setFont(sans(15, Font.PLAIN));
    c.setForeground(INK);
    c.setMaximumRowCount(8);
    FocusAdapter repaint =
        new FocusAdapter() {
          @Override
          public void focusGained(FocusEvent e) {
            c.repaint();
          }

          @Override
          public void focusLost(FocusEvent e) {
            c.repaint();
          }
        };
    c.addFocusListener(repaint);
    if (c.isEditable() && c.getEditor().getEditorComponent() instanceof JTextField ed) {
      ed.setBorder(new EmptyBorder(0, 13, 0, 0));
      ed.setOpaque(false);
      ed.setFont(sans(15, Font.PLAIN));
      ed.setForeground(INK);
      ed.addFocusListener(repaint);
    }
    return c;
  }

  /** Label above a control with a place for an inline error underneath. */
  static final class Field extends Col {
    final JComponent control;
    private final Wrap title;
    private final Wrap error = new Wrap("", 13, Font.PLAIN, BAD);

    Field(String name, JComponent control) {
      this.control = control;
      title = new Wrap(name, 13, Font.BOLD, INK);
      control.getAccessibleContext().setAccessibleName(name);
      error.setVisible(false);
      put(title);
      gap(6);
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
      if (control instanceof Flag f) f.setError(true);
      invalidateTree(this);
      revalidate();
    }

    void clear() {
      if (!error.isVisible()) return;
      error.setVisible(false);
      control.getAccessibleContext().setAccessibleDescription(null);
      if (control instanceof Flag f) f.setError(false);
      invalidateTree(this);
      revalidate();
    }

    boolean failed() {
      return error.isVisible();
    }
  }

  /** A rounded check box with a 1.5px focus ring. */
  static JCheckBox check(String text) {
    JCheckBox b = new JCheckBox(text);
    b.setOpaque(false);
    b.setFont(sans(14, Font.PLAIN));
    b.setForeground(INK);
    b.setFocusPainted(false);
    b.setIconTextGap(10);
    b.setIcon(new BoxIcon());
    b.setSelectedIcon(new BoxIcon());
    b.setDisabledIcon(new BoxIcon());
    b.setDisabledSelectedIcon(new BoxIcon());
    b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    return b;
  }

  private static final class BoxIcon implements Icon {
    public int getIconWidth() {
      return 20;
    }

    public int getIconHeight() {
      return 20;
    }

    public void paintIcon(Component c, Graphics gr, int x, int y) {
      AbstractButton b = (AbstractButton) c;
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      boolean on = b.isSelected(), enabled = b.isEnabled();
      g.setColor(on ? (enabled ? Theme.PRIMARY : Theme.DISABLED_FILL) : CARD);
      g.fillRoundRect(x, y, 19, 19, 6, 6);
      g.setColor(on ? (enabled ? Theme.PRIMARY : Theme.DISABLED_FILL) : enabled ? Theme.OUTLINE : Theme.BORDER);
      g.drawRoundRect(x, y, 19, 19, 6, 6);
      if (on) {
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(x + 5, y + 10, x + 8, y + 13);
        g.drawLine(x + 8, y + 13, x + 14, y + 6);
      }
      if (b.isFocusOwner()) {
        g.setColor(Theme.RING);
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(x - 2, y - 2, 22, 22, 8, 8);
      }
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- buttons

  enum Kind {
    PRIMARY,
    SECONDARY,
    LINK,
    NAV
  }

  /**
   * A rounded shape inset by 1px on every side. Stroking a border exactly on the component edge
   * lets the clip shave the outer half of the stroke (visible on Windows as flattened arcs), so
   * every pill, tile and input outline is drawn from this inset shape instead.
   */
  static java.awt.geom.RoundRectangle2D.Float inset(float w, float h, float arc) {
    return new java.awt.geom.RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, arc, arc);
  }

  /** Arc of a full pill inside {@link #inset}. */
  static float pillArc(float w, float h) {
    return Math.min(h - 2f, w - 2f);
  }

  /** Antialiasing plus un-normalised strokes, so thin outlines keep their curves. */
  static void smooth(Graphics2D g) {
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    g.setStroke(new BasicStroke(1f));
  }

  /** A 1.5px accent ring inside the control's outline, pill or tile shaped. */
  private static void ring(Graphics2D g, int w, int h, int arc) {
    g.setStroke(new BasicStroke(1.5f));
    g.setColor(Theme.RING);
    g.draw(new java.awt.geom.RoundRectangle2D.Float(0.75f, 0.75f, w - 1.5f, h - 1.5f, arc, arc));
  }

  static final class Btn extends JButton {
    final Kind kind;
    private boolean hover, current, byMouse;

    Btn(String text, Kind kind, Runnable action) {
      super(text);
      this.kind = kind;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setRolloverEnabled(true);
      setFont(sans(14, kind == Kind.NAV ? MEDIUM : Font.BOLD));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      setHorizontalAlignment(CENTER);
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

            @Override
            public void mousePressed(MouseEvent e) {
              byMouse = true;
            }
          });
      addFocusListener(
          new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
              byMouse = false;
              repaint();
            }
          });
    }

    private boolean tight() {
      return Boolean.TRUE.equals(getClientProperty("tight"));
    }

    private boolean compact() {
      return Boolean.TRUE.equals(getClientProperty("compact"));
    }

    void setCurrent(boolean on) {
      current = on;
      if (kind == Kind.NAV) setFont(sans(14, on ? Font.BOLD : MEDIUM));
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
        case PRIMARY, SECONDARY -> new Dimension(Math.max(tight() ? 64 : 76, w + (tight() ? 24 : 32)), Boolean.TRUE.equals(getClientProperty("pill36")) ? 34 : 40);
        case LINK -> new Dimension(w + 6, 26);
        case NAV -> new Dimension(w + (compact() ? 18 : 30), 36);
      };
    }

    @Override
    public Dimension getMinimumSize() {
      return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
      return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      int w = getWidth(), h = getHeight();
      boolean on = isEnabled(), pressed = getModel().isPressed();
      Color bg = null, fg, border = null;
      switch (kind) {
        case PRIMARY -> {
          bg = !on ? Theme.DISABLED_FILL : pressed ? Theme.PRIMARY_DOWN : hover ? Theme.PRIMARY_HOVER : Theme.PRIMARY;
          fg = Color.WHITE;
        }
        case SECONDARY -> {
          boolean danger = Boolean.TRUE.equals(getClientProperty("danger"));
          bg = !on ? Theme.SUBTLE : danger ? (pressed ? Theme.BAD_LINE : hover ? Theme.BAD_BG : CARD) : current ? Theme.ICE : pressed ? Theme.BORDER : hover ? Theme.SUBTLE : CARD;
          fg = on ? (danger ? BAD : current ? Theme.ICE_TEXT : INK) : DISABLED;
          border = danger && on ? Theme.BAD_LINE : current && on ? Theme.PRIMARY : Theme.OUTLINE;
        }
        case NAV -> {
          bg = current ? Theme.ICE : hover && on ? Theme.SUBTLE : null;
          fg = current ? Theme.ICE_TEXT : on ? Theme.TAB_TEXT : DISABLED;
        }
        default -> fg = on ? INK : DISABLED;
      }
      smooth(g);
      float arc = kind == Kind.LINK ? 6 : pillArc(w, h);
      if (bg != null) {
        g.setColor(bg);
        g.fill(inset(w, h, arc));
      }
      if (border != null) {
        g.setColor(border);
        g.draw(inset(w, h, arc));
      }
      g.setFont(getFont());
      FontMetrics fm = g.getFontMetrics();
      String t = getText();
      int tw = fm.stringWidth(t);
      if (kind != Kind.LINK && tw > w - 24 && t.length() > 1) {
        while (t.length() > 1 && fm.stringWidth(t + "…") > w - 24) t = t.substring(0, t.length() - 1);
        t = t.strip() + "…";
        tw = fm.stringWidth(t);
        if (getToolTipText() == null) setToolTipText(getText());
      }
      int tx = (w - tw) / 2;
      int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
      g.setColor(fg);
      g.drawString(t, tx, ty);
      if (kind == Kind.LINK && on) g.drawLine(tx, ty + 2, tx + tw, ty + 2);
      if (isFocusOwner() && !byMouse) ring(g, w, h, (int) arc + 2);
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

  /** One calendar day: a rounded tile with a soft hover and a dark selection. */
  static final class DayBtn extends JToggleButton {
    private final boolean today;
    private boolean byMouse, hover;

    DayBtn(int day, boolean today) {
      super("" + day);
      this.today = today;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setRolloverEnabled(true);
      setFont(sans(14, Font.PLAIN));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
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

            @Override
            public void mousePressed(MouseEvent e) {
              byMouse = true;
            }
          });
      addFocusListener(
          new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
              byMouse = false;
              repaint();
            }
          });
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(32, 38);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      boolean on = isEnabled(), sel = isSelected();
      g.setColor(sel ? Theme.ICE : !on ? Theme.SUBTLE : hover ? Theme.SUBTLE : CARD);
      smooth(g);
      g.fill(inset(w, h, 10));
      g.setColor(sel ? Theme.ICE_LINE : hover && on ? Theme.OUTLINE : Theme.BORDER);
      if (on || sel) g.draw(inset(w, h, 10));
      if (today) {
        int d = Math.min(w, h) - 4;
        g.setColor(Theme.PRIMARY);
        g.setStroke(new BasicStroke(1.8f));
        g.drawOval((w - d) / 2, (h - d) / 2, d - 1, d - 1);
      }
      g.setFont(getFont().deriveFont(sel || today ? Font.BOLD : Font.PLAIN));
      FontMetrics fm = g.getFontMetrics();
      g.setColor(sel ? Theme.ICE_TEXT : on ? INK : DISABLED);
      g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
      if (isFocusOwner() && !byMouse) ring(g, w, h, 10);
      g.dispose();
    }
  }

  /** A selectable pill: dark and filled when chosen, white with an outline when not. */
  static final class Chip extends JToggleButton {
    private boolean byMouse, hover;

    Chip(String text) {
      super(text);
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setRolloverEnabled(true);
      setFont(sans(14, Font.PLAIN));
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      getAccessibleContext().setAccessibleName(text);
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

            @Override
            public void mousePressed(MouseEvent e) {
              byMouse = true;
            }
          });
      addFocusListener(
          new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
              byMouse = false;
              repaint();
            }
          });
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(getFontMetrics(sans(14, Font.BOLD)).stringWidth(getText()) + 30, 34);
    }

    @Override
    public Dimension getMaximumSize() {
      return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      boolean sel = isSelected();
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(sel ? Theme.ICE : hover ? Theme.SUBTLE : CARD);
      smooth(g);
      g.fill(inset(w, h, pillArc(w, h)));
      g.setColor(sel ? Theme.PRIMARY : Theme.OUTLINE);
      g.draw(inset(w, h, pillArc(w, h)));
      g.setFont(sans(14, sel ? Font.BOLD : MEDIUM));
      FontMetrics fm = g.getFontMetrics();
      g.setColor(sel ? Theme.ICE_TEXT : INK);
      g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
      if (isFocusOwner() && !byMouse) ring(g, w, h, h);
      g.dispose();
    }
  }

  /** Flow layout that wraps onto new rows and reports the wrapped height. */
  static final class WrapLayout extends FlowLayout {
    WrapLayout(int align, int hgap, int vgap) {
      super(align, hgap, vgap);
    }

    @Override
    public Dimension preferredLayoutSize(Container t) {
      return measure(t);
    }

    @Override
    public Dimension minimumLayoutSize(Container t) {
      Dimension d = measure(t);
      d.width = 40;
      return d;
    }

    /** Lays out as FlowLayout does, then narrows any item wider than the row so it never overflows. */
    @Override
    public void layoutContainer(Container t) {
      super.layoutContainer(t);
      int max = t.getWidth() - t.getInsets().left - t.getInsets().right - getHgap() * 2;
      if (max <= 40) return;
      for (Component c : t.getComponents())
        if (c.isVisible() && c.getWidth() > max) c.setSize(max, c.getHeight());
    }

    private Dimension measure(Container t) {
      synchronized (t.getTreeLock()) {
        int tw = t.getWidth();
        if (tw <= 0) {
          Container p = t.getParent();
          if (p == null || p.getWidth() <= 0) measuredBlind = true;
          tw = p != null && p.getWidth() > 0 ? p.getWidth() : 360;
        }
        Insets in = t.getInsets();
        int max = tw - in.left - in.right - getHgap() * 2;
        int x = 0, rowH = 0, h = in.top + in.bottom + getVgap() * 2, w = 0;
        boolean first = true;
        for (Component c : t.getComponents()) {
          if (!c.isVisible()) continue;
          Dimension d = c.getPreferredSize();
          d.width = Math.min(d.width, Math.max(40, max));
          if (!first && x + d.width > max) {
            h += rowH + getVgap();
            w = Math.max(w, x);
            x = 0;
            rowH = 0;
          }
          x += d.width + getHgap();
          rowH = Math.max(rowH, d.height);
          first = false;
        }
        h += rowH;
        w = Math.max(w, x);
        return new Dimension(w + in.left + in.right + getHgap(), h);
      }
    }
  }

  /** A wrapping row of pills. */
  static JPanel wrap(Component... items) {
    JPanel p =
        new JPanel(new WrapLayout(FlowLayout.LEFT, 8, 8)) {
          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }
        };
    p.setOpaque(false);
    p.setBorder(new EmptyBorder(-4, -8, -4, 0));
    p.setAlignmentX(Component.LEFT_ALIGNMENT);
    for (Component c : items) p.add(c);
    return p;
  }

  // ---------------------------------------------------------------- pills

  enum Tone {
    OK(Theme.OK_BG, Theme.OK_FG, Theme.OK_LINE),
    WARN(Theme.WARN_BG, Theme.WARN_FG, Theme.WARN_LINE),
    BAD(Theme.BAD_BG, Theme.BAD_FG, Theme.BAD_LINE),
    INFO(Theme.INFO_BG, Theme.INFO_FG, Theme.INFO_LINE),
    NEUTRAL(Theme.SUBTLE, Theme.MUTED, Theme.BORDER),
    DARK(Theme.PRIMARY, Color.WHITE, Theme.PRIMARY);

    final Color bg, fg, line;

    Tone(Color bg, Color fg, Color line) {
      this.bg = bg;
      this.fg = fg;
      this.line = line;
    }
  }

  /** Soft tinted status badge. */
  static final class Pill extends JLabel {
    private final Tone tone;

    Pill(String text, Tone tone) {
      super(text);
      this.tone = tone;
      putClientProperty("html.disable", Boolean.TRUE);
      setFont(sans(12, Font.BOLD));
      setForeground(tone.fg);
      setBorder(new EmptyBorder(4, 11, 4, 11));
      setAlignmentX(Component.LEFT_ALIGNMENT);
      setOpaque(false);
    }

    @Override
    public Dimension getMaximumSize() {
      return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      smooth(g);
      float arc = pillArc(getWidth(), getHeight());
      g.setColor(tone.bg);
      g.fill(inset(getWidth(), getHeight(), arc));
      g.setColor(tone.line);
      g.draw(inset(getWidth(), getHeight(), arc));
      g.dispose();
      super.paintComponent(gr);
    }
  }

  static Pill pill(String text, Tone tone) {
    return new Pill(text, tone);
  }

  // ---------------------------------------------------------------- banner

  /** Inline message in a tinted rounded box. Hidden until it has something to say. */
  static final class Banner extends JPanel {
    private final Wrap text;
    private final boolean bad;
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));

    Banner(boolean bad) {
      super(new BorderLayout(12, 0));
      this.bad = bad;
      setOpaque(false);
      setBorder(new EmptyBorder(12, 16, 12, 16));
      text = new Wrap("", 14, Font.PLAIN, bad ? Theme.BAD_FG : INK);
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

    /** Adds a button that stays with the banner, such as Retry. */
    void action(Component b) {
      actions.add(b);
      actions.setVisible(true);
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
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      smooth(g);
      g.setColor(bad ? Theme.BAD_BG : Theme.ICE);
      g.fill(inset(getWidth(), getHeight(), 12));
      g.setColor(bad ? Theme.BAD_LINE : Theme.ICE_LINE);
      g.draw(inset(getWidth(), getHeight(), 12));
      g.dispose();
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
    t.setRowHeight(40);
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
            l.setFont(sans(12, Font.BOLD));
            l.setForeground(MUTED);
            l.setBackground(Theme.SUBTLE);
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
    t.getTableHeader().setPreferredSize(new Dimension(10, 36));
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
