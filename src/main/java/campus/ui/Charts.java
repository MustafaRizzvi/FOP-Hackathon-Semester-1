package campus.ui;

import static campus.ui.Style.*;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.*;
import java.time.LocalDate;
import java.time.YearMonth;
import javax.swing.*;

/**
 * Small charts drawn with Java2D. Every chart labels its values directly or through a legend, so
 * colour never carries meaning alone, and hovering shows the exact figure.
 */
final class Charts {
  private Charts() {}

  private static void hints(Graphics2D g) {
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
  }

  /** A compact RM label for axis ticks: "RM 120", "RM 1.2k". */
  static String tick(long sen) {
    double rm = sen / 100.0;
    if (rm >= 1000) return String.format(java.util.Locale.ENGLISH, "RM %.1fk", rm / 1000);
    if (rm == Math.rint(rm)) return String.format(java.util.Locale.ENGLISH, "RM %.0f", rm);
    return String.format(java.util.Locale.ENGLISH, "RM %.2f", rm);
  }

  /** A "nice" axis maximum at or above {@code max}, with four even steps. */
  static long niceMax(long max) {
    if (max <= 0) return 400;
    double raw = max / 4.0;
    double mag = Math.pow(10, Math.floor(Math.log10(raw)));
    double[] steps = {1, 2, 2.5, 5, 10};
    for (double s : steps) if (s * mag >= raw) return (long) Math.ceil(s * mag * 4);
    return (long) Math.ceil(10 * mag * 4);
  }

  // ---------------------------------------------------------------- meter

  /** A thin rounded progress bar. */
  /** Base for drawn charts: transparent, and visible to screen readers (plain JComponent is not). */
  abstract static class Plot extends JPanel {
    Plot() {
      super(null);
      setOpaque(false);
    }
  }

  static final class Meter extends Plot {
    private double value;
    private Color fill;

    Meter(double value, Color fill) {
      this.value = value;
      this.fill = fill;
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    void set(double value, Color fill) {
      this.value = value;
      this.fill = fill;
      repaint();
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(60, 8);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 8);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight();
      g.setColor(Theme.TRACK);
      g.fill(new RoundRectangle2D.Double(0, 0, w, h, h, h));
      double v = Math.max(0, Math.min(1, value));
      if (v > 0) {
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Double(0, 0, Math.max(h, w * v), h, h, h));
      }
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- tick strip

  /**
   * A progress strip of thin vertical ticks. Used ticks are solid ink, the current position gets a
   * tall mint marker, and the rest stay light. With {@code segments} set, each tick block stands
   * for one item (for example one planned lunch) and {@code states} colours each block.
   */
  static final class Ticks extends Plot {
    private double value;
    private boolean over;
    private int[] states;

    Ticks(double value, boolean over) {
      this.value = value;
      this.over = over;
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    /** One block per item: 0 to come, 1 done, 2 now, 3 missed. */
    static Ticks blocks(int[] states) {
      Ticks t = new Ticks(0, false);
      t.states = states;
      return t;
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(80, 26);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 26);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight();
      if (states != null) {
        int n = Math.max(1, states.length), gap = 4;
        double bw = (w - gap * (n - 1)) / (double) n;
        for (int i = 0; i < states.length; i++) {
          double x = i * (bw + gap);
          int st = states[i];
          Color c = st == 1 ? Theme.PRIMARY : st == 2 ? Theme.MINT : st == 3 ? Theme.BAD_LINE : Theme.TRACK;
          g.setColor(c);
          double top = st == 2 ? 0 : 5;
          g.fill(new RoundRectangle2D.Double(x, top, Math.max(2, bw), h - top - (st == 2 ? 0 : 1), 5, 5));
          if (st == 2) {
            g.setColor(Theme.PRIMARY);
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new RoundRectangle2D.Double(x + 0.6, 0.6, Math.max(2, bw) - 1.2, h - 1.2, 5, 5));
          }
        }
        g.dispose();
        return;
      }
      double v = Math.max(0, Math.min(1, value));
      int step = 4, tw = 2;
      double split = w * v;
      // Solid used part, then light ticks for what is left.
      if (v > 0) {
        g.setColor(over ? Theme.BAD_FG : Theme.PRIMARY);
        g.fill(new RoundRectangle2D.Double(0, 5, Math.max(6, split), h - 6, 5, 5));
      }
      g.setColor(Theme.OUTLINE);
      for (double x = Math.max(split + 6, 0); x < w - 1; x += step) g.fillRect((int) x, 7, tw, h - 9);
      // Marker at the current position.
      if (!over) {
        int mx = (int) Math.max(0, Math.min(w - 6, split - 3));
        g.setColor(Theme.MINT);
        g.fill(new RoundRectangle2D.Double(mx, 0, 6, h, 4, 4));
        g.setColor(Theme.PRIMARY);
        g.draw(new RoundRectangle2D.Double(mx + 0.5, 0.5, 5, h - 1, 4, 4));
      }
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- gauge

  /** A half-ring gauge with the share in the middle, as a big percentage. */
  static final class Gauge extends Plot {
    private final double value;
    private final boolean over;
    private final String caption;

    Gauge(double value, boolean over, String caption) {
      this.value = value;
      this.over = over;
      this.caption = caption;
      setAlignmentX(Component.LEFT_ALIGNMENT);
      int pct = (int) Math.round(Math.max(0, value) * 100);
      getAccessibleContext().setAccessibleName(pct + " percent " + caption);
      setToolTipText(pct + "% " + caption);
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(160, 96);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 96);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight();
      int stroke = 10;
      int d = Math.min(w - stroke - 4, (h - stroke / 2 - 2) * 2);
      int x = (w - d) / 2, y = stroke / 2 + 1;
      g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(Theme.TRACK);
      g.draw(new Arc2D.Double(x, y, d, d, 180, -180, Arc2D.OPEN));
      double v = Math.max(0, Math.min(1, value));
      if (v > 0) {
        g.setColor(over ? Theme.BAD_FG : Theme.PRIMARY);
        g.draw(new Arc2D.Double(x, y, d, d, 180, -180 * v, Arc2D.OPEN));
        double a = Math.toRadians(180 - 180 * v);
        double cx = x + d / 2.0 + Math.cos(a) * d / 2.0, cy = y + d / 2.0 - Math.sin(a) * d / 2.0;
        g.setColor(Theme.MINT);
        g.fill(new Ellipse2D.Double(cx - 8, cy - 8, 16, 16));
        g.setStroke(new BasicStroke(2f));
        g.setColor(Color.WHITE);
        g.draw(new Ellipse2D.Double(cx - 8, cy - 8, 16, 16));
      }
      String pct = Math.round(Math.max(0, value) * 100) + "";
      g.setFont(sans(28, MEDIUM));
      FontMetrics fm = g.getFontMetrics();
      g.setFont(sans(13, MEDIUM));
      FontMetrics sm = g.getFontMetrics();
      int tw = fm.stringWidth(pct) + 2 + sm.stringWidth("%");
      int base = y + d / 2 - 2;
      g.setFont(sans(28, MEDIUM));
      g.setColor(over ? Theme.BAD_FG : INK);
      g.drawString(pct, (w - tw) / 2, base);
      g.setFont(sans(13, MEDIUM));
      g.drawString("%", (w - tw) / 2 + fm.stringWidth(pct) + 2, base - fm.getAscent() + sm.getAscent() + 2);
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- big figure

  /** A large figure with a small raised unit before it, such as a raised "RM" before 188.70. */
  static final class Figure extends Plot {
    private String unit, number;
    private Color color;
    private final int size;

    Figure(String unit, String number, int size, Color color) {
      this.unit = unit;
      this.number = number;
      this.size = size;
      this.color = color;
      setAlignmentX(Component.LEFT_ALIGNMENT);
      getAccessibleContext().setAccessibleName(text());
    }

    /** Splits "RM 12.50" or "−RM 3.00" into its unit and number. */
    static Figure money(String formatted, int size, Color color) {
      String neg = formatted.startsWith("−") || formatted.startsWith("-") ? "−" : "";
      String rest = neg.isEmpty() ? formatted : formatted.substring(1);
      if (rest.startsWith("RM ")) return new Figure("RM", neg + rest.substring(3), size, color);
      return new Figure("", formatted, size, color);
    }

    String text() {
      return unit.isEmpty() ? number : unit + " " + number;
    }

    @Override
    public Dimension getPreferredSize() {
      FontMetrics big = getFontMetrics(sans(size, MEDIUM)), small = getFontMetrics(sans(Math.max(11, size * 2 / 5), Font.BOLD));
      int w = big.stringWidth(number) + (unit.isEmpty() ? 0 : small.stringWidth(unit) + 4);
      return new Dimension(w + 2, big.getAscent() + big.getDescent() / 2 + 2);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      Font bigF = sans(size, MEDIUM), smallF = sans(Math.max(11, size * 2 / 5), Font.BOLD);
      FontMetrics big = g.getFontMetrics(bigF), small = g.getFontMetrics(smallF);
      int base = big.getAscent();
      int x = 0;
      g.setColor(color);
      if (!unit.isEmpty()) {
        g.setFont(smallF);
        g.drawString(unit, x, base - big.getAscent() + small.getAscent() + Math.max(2, size / 9));
        x += small.stringWidth(unit) + 4;
      }
      g.setFont(bigF);
      g.drawString(number, x, base);
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- stacked bar

  record Segment(String name, long value, Color color) {}

  /** One horizontal bar split into parts of a whole, with a 2px gap between parts. */
  static final class StackBar extends Plot {
    private final Segment[] parts;
    private final long whole;

    StackBar(long whole, Segment... parts) {
      this.parts = parts;
      long sum = 0;
      for (Segment p : parts) sum += Math.max(0, p.value());
      this.whole = Math.max(whole, sum);
      setAlignmentX(Component.LEFT_ALIGNMENT);
      setToolTipText("");
      getAccessibleContext().setAccessibleName("Allowance breakdown");
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(120, 22);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 22);
    }

    private double[] edges() {
      double[] x = new double[parts.length + 1];
      double w = getWidth();
      for (int i = 0; i < parts.length; i++)
        x[i + 1] = x[i] + (whole == 0 ? 0 : w * Math.max(0, parts[i].value()) / whole);
      return x;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
      double[] x = edges();
      for (int i = 0; i < parts.length; i++)
        if (e.getX() >= x[i] && e.getX() < x[i + 1])
          return parts[i].name() + ": " + rm(parts[i].value()) + " (" + pct(parts[i].value(), whole) + ")";
      return null;
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight();
      Shape track = new RoundRectangle2D.Double(0, 0, w, h, 8, 8);
      g.setColor(Theme.TRACK);
      g.fill(track);
      g.clip(track);
      double[] x = edges();
      for (int i = 0; i < parts.length; i++) {
        double a = x[i], b = x[i + 1];
        if (b - a < 0.5) continue;
        g.setColor(parts[i].color());
        double gap = i < parts.length - 1 && b < w - 1 ? 2 : 0;
        g.fill(new Rectangle2D.Double(a, 0, Math.max(1, b - a - gap), h));
      }
      g.dispose();
    }
  }

  static String pct(long part, long whole) {
    if (whole <= 0) return "0%";
    double p = 100.0 * part / whole;
    return p > 0 && p < 1 ? "<1%" : String.format(java.util.Locale.ENGLISH, "%.0f%%", p);
  }

  /** A legend row: swatch, name, amount and share. */
  static JComponent legendRow(String name, long value, long whole, Color color) {
    JPanel row = new JPanel(new BorderLayout(10, 0));
    row.setOpaque(false);
    JLabel n = label(name, 14, INK);
    n.setIcon(swatch(color));
    n.setIconTextGap(10);
    n.setMinimumSize(new Dimension(20, n.getPreferredSize().height));
    row.add(n, BorderLayout.CENTER);
    JLabel v = label(rm(value) + "   " + pct(value, whole), 14, MEDIUM, INK);
    v.setHorizontalAlignment(SwingConstants.RIGHT);
    row.add(v, BorderLayout.EAST);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.setBorder(new javax.swing.border.EmptyBorder(4, 0, 4, 0));
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  static Icon swatch(Color color) {
    return new Icon() {
      public int getIconWidth() {
        return 12;
      }

      public int getIconHeight() {
        return 12;
      }

      public void paintIcon(Component c, Graphics gr, int x, int y) {
        Graphics2D g = (Graphics2D) gr.create();
        hints(g);
        g.setColor(color);
        g.fillRoundRect(x, y, 12, 12, 4, 4);
        g.dispose();
      }
    };
  }

  // ---------------------------------------------------------------- pace line

  /**
   * Cumulative food spending through the month against the even pace that would use the whole
   * food budget by the last day.
   */
  static final class PaceChart extends Plot {
    private final YearMonth month;
    private final long[] cumulative;
    private final int lastDay;
    private final long target;
    private int hoverDay = -1;
    private static final int LEFT = 64, RIGHT = 16, TOP = 14, BOTTOM = 28;

    /** {@code daily[d]} is food spent on day {@code d} (1-based); days after {@code lastDay} are not drawn. */
    PaceChart(YearMonth month, long[] daily, int lastDay, long target) {
      this.month = month;
      this.lastDay = Math.max(0, Math.min(lastDay, month.lengthOfMonth()));
      this.target = target;
      cumulative = new long[month.lengthOfMonth() + 1];
      for (int d = 1; d <= month.lengthOfMonth(); d++) cumulative[d] = cumulative[d - 1] + (d < daily.length ? daily[d] : 0);
      setToolTipText("");
      getAccessibleContext().setAccessibleName("Food spending pace");
      setAlignmentX(Component.LEFT_ALIGNMENT);
      addMouseMotionListener(
          new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
              int d = dayAt(e.getX());
              if (d != hoverDay) {
                hoverDay = d;
                repaint();
              }
            }
          });
      addMouseListener(
          new java.awt.event.MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
              hoverDay = -1;
              repaint();
            }
          });
    }

    private long max() {
      return niceMax(Math.max(target, cumulative[Math.max(1, lastDay)]));
    }

    private double x(double day) {
      int n = month.lengthOfMonth();
      return LEFT + (getWidth() - LEFT - RIGHT) * (day - 1) / Math.max(1, n - 1);
    }

    private double y(long v) {
      return TOP + (getHeight() - TOP - BOTTOM) * (1 - (double) v / max());
    }

    private int dayAt(int px) {
      int n = month.lengthOfMonth();
      double t = (px - LEFT) / (double) Math.max(1, getWidth() - LEFT - RIGHT);
      int d = (int) Math.round(1 + t * (n - 1));
      return d < 1 || d > n ? -1 : d;
    }

    private long pace(int day) {
      return Math.round((double) target * day / month.lengthOfMonth());
    }

    @Override
    public String getToolTipText(MouseEvent e) {
      int d = dayAt(e.getX());
      if (d < 1) return null;
      String when = date(month.atDay(d));
      if (d > lastDay) return when + ": even pace " + rm(pace(d));
      return when + ": spent " + rm(cumulative[d]) + " · even pace " + rm(pace(d));
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(300, 230);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 230);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight(), n = month.lengthOfMonth();
      g.setFont(sans(11, Font.PLAIN));
      FontMetrics fm = g.getFontMetrics();
      long top = max();
      for (int i = 0; i <= 4; i++) {
        long v = top * i / 4;
        int yy = (int) Math.round(y(v));
        g.setColor(i == 0 ? Theme.OUTLINE : Theme.GRID);
        g.drawLine(LEFT, yy, w - RIGHT, yy);
        g.setColor(MUTED);
        String t = tick(v);
        g.drawString(t, LEFT - 8 - fm.stringWidth(t), yy + fm.getAscent() / 2 - 1);
      }
      int[] marks = {1, 8, 15, 22, n};
      for (int d : marks) {
        String t = d + " " + month.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH);
        int xx = (int) Math.round(x(d));
        int tx = Math.max(LEFT - 8, Math.min(w - RIGHT - fm.stringWidth(t), xx - fm.stringWidth(t) / 2));
        if (d == 22 && x(n) - x(22) < fm.stringWidth(t) + 24) continue;
        g.drawString(t, tx, h - 8);
      }
      // even pace: dashed neutral line
      g.setColor(new Color(0x98, 0xA2, 0xB3));
      g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {5f, 5f}, 0f));
      g.draw(new Line2D.Double(x(1), y(0), x(n), y(target)));
      // actual cumulative spending
      if (lastDay >= 1) {
        Path2D line = new Path2D.Double();
        line.moveTo(x(1), y(cumulative[1]));
        for (int d = 2; d <= lastDay; d++) line.lineTo(x(d), y(cumulative[d]));
        Path2D area = new Path2D.Double(line);
        area.lineTo(x(lastDay), y(0));
        area.lineTo(x(1), y(0));
        area.closePath();
        g.setColor(new Color(Theme.SERIES_FOOD.getRed(), Theme.SERIES_FOOD.getGreen(), Theme.SERIES_FOOD.getBlue(), 28));
        g.fill(area);
        g.setColor(Theme.SERIES_FOOD);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(line);
        double ex = x(lastDay), ey = y(cumulative[lastDay]);
        g.setColor(CARD);
        g.fill(new Ellipse2D.Double(ex - 6, ey - 6, 12, 12));
        g.setColor(Theme.SERIES_FOOD);
        g.fill(new Ellipse2D.Double(ex - 4, ey - 4, 8, 8));
      }
      if (hoverDay >= 1) {
        double hx = x(hoverDay);
        g.setColor(Theme.OUTLINE);
        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Double(hx, TOP, hx, h - BOTTOM));
        if (hoverDay <= lastDay) {
          double hy = y(cumulative[hoverDay]);
          g.setColor(CARD);
          g.fill(new Ellipse2D.Double(hx - 6, hy - 6, 12, 12));
          g.setColor(Theme.SERIES_FOOD);
          g.fill(new Ellipse2D.Double(hx - 4, hy - 4, 8, 8));
        }
      }
      g.dispose();
    }
  }

  // ---------------------------------------------------------------- lunch bars

  record Lunch(LocalDate date, long amount, String what) {}

  /** One bar per logged lunch, with a dashed line at the planned amount per lunch. */
  static final class LunchBars extends Plot {
    private final Lunch[] lunches;
    private final long planned;
    private int hover = -1;
    private static final int LEFT = 64, RIGHT = 12, TOP = 22, BOTTOM = 28;

    LunchBars(Lunch[] lunches, long planned) {
      this.lunches = lunches;
      this.planned = planned;
      setToolTipText("");
      getAccessibleContext().setAccessibleName("Spending per lunch");
      setAlignmentX(Component.LEFT_ALIGNMENT);
      addMouseMotionListener(
          new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
              int i = barAt(e.getX());
              if (i != hover) {
                hover = i;
                repaint();
              }
            }
          });
      addMouseListener(
          new java.awt.event.MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
              hover = -1;
              repaint();
            }
          });
    }

    private long max() {
      long m = planned;
      for (Lunch l : lunches) m = Math.max(m, l.amount());
      return niceMax(m);
    }

    private double slot() {
      return (getWidth() - LEFT - RIGHT) / (double) Math.max(1, lunches.length);
    }

    private int barAt(int px) {
      if (lunches.length == 0) return -1;
      int i = (int) Math.floor((px - LEFT) / slot());
      return i < 0 || i >= lunches.length ? -1 : i;
    }

    private double y(long v) {
      return TOP + (getHeight() - TOP - BOTTOM) * (1 - (double) v / max());
    }

    @Override
    public String getToolTipText(MouseEvent e) {
      int i = barAt(e.getX());
      if (i < 0) return null;
      Lunch l = lunches[i];
      long d = l.amount() - planned;
      return date(l.date()) + ": " + rm(l.amount()) + " · " + l.what()
          + (planned > 0 ? (d == 0 ? " · on plan" : " · " + rm(Math.abs(d)) + (d > 0 ? " over plan" : " under plan")) : "");
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(300, 230);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, 230);
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      hints(g);
      int w = getWidth(), h = getHeight();
      g.setFont(sans(11, Font.PLAIN));
      FontMetrics fm = g.getFontMetrics();
      long top = max();
      for (int i = 0; i <= 4; i++) {
        long v = top * i / 4;
        int yy = (int) Math.round(y(v));
        g.setColor(i == 0 ? Theme.OUTLINE : Theme.GRID);
        g.drawLine(LEFT, yy, w - RIGHT, yy);
        g.setColor(MUTED);
        String t = tick(v);
        g.drawString(t, LEFT - 8 - fm.stringWidth(t), yy + fm.getAscent() / 2 - 1);
      }
      double s = slot();
      double bw = Math.max(6, Math.min(36, s * 0.56));
      boolean showDates = s >= 40;
      for (int i = 0; i < lunches.length; i++) {
        Lunch l = lunches[i];
        double cx = LEFT + s * i + s / 2;
        double y0 = y(0), y1 = y(l.amount());
        g.setColor(i == hover ? new Color(0x1B, 0x64, 0xBE) : Theme.SERIES_FOOD);
        Path2D bar = new Path2D.Double();
        double r = Math.min(4, bw / 2);
        bar.moveTo(cx - bw / 2, y0);
        bar.lineTo(cx - bw / 2, y1 + r);
        bar.quadTo(cx - bw / 2, y1, cx - bw / 2 + r, y1);
        bar.lineTo(cx + bw / 2 - r, y1);
        bar.quadTo(cx + bw / 2, y1, cx + bw / 2, y1 + r);
        bar.lineTo(cx + bw / 2, y0);
        bar.closePath();
        g.fill(bar);
        if (showDates || i == 0 || i == lunches.length - 1) {
          g.setColor(MUTED);
          String t = String.valueOf(l.date().getDayOfMonth());
          g.drawString(t, (float) (cx - fm.stringWidth(t) / 2.0), h - 8);
        }
      }
      if (planned > 0) {
        double py = y(planned);
        g.setColor(Theme.TEXT);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[] {6f, 4f}, 0f));
        g.draw(new Line2D.Double(LEFT, py, w - RIGHT, py));
        String t = "Plan " + rm(planned);
        g.setFont(sans(11, Font.BOLD));
        FontMetrics bf = g.getFontMetrics();
        int tx = w - RIGHT - bf.stringWidth(t) - 4;
        g.setColor(CARD);
        g.fillRect(tx - 4, (int) py - bf.getAscent() - 6, bf.stringWidth(t) + 8, bf.getAscent() + 4);
        g.setColor(Theme.TEXT);
        g.drawString(t, tx, (int) py - 5);
      }
      g.dispose();
    }
  }
}
