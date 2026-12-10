package campus.ui;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import javax.swing.*;

/** Line icons drawn with Java2D on a 24-unit grid, so they stay crisp at any size. */
final class Icons {
  private Icons() {}

  static final int DASHBOARD = 0, CHAT = 1, LEDGER = 2, PLAN = 3, USER = 4, CLOSE = 5, PLUS = 6,
      MINUS = 7, CART = 8, DOWNLOAD = 9, SEARCH = 10, SPARK = 11, RESET = 12, CHEVRON = 13,
      CHECK = 14, INFO = 15, ALERT = 16, SEND = 17, EDIT = 18, HISTORY = 19, ARROW = 20,
      WALLET = 21, CALENDAR = 22, MENU = 23, OPEN = 24;

  /** An icon of {@code size} pixels in {@code color}. */
  static Icon icon(int which, int size, Color color) {
    return new Icon() {
      public int getIconWidth() {
        return size;
      }

      public int getIconHeight() {
        return size;
      }

      public void paintIcon(Component c, Graphics gr, int x, int y) {
        Graphics2D g = (Graphics2D) gr.create();
        g.translate(x, y);
        paint(g, which, size, c == null || c.isEnabled() ? color : Theme.DISABLED);
        g.dispose();
      }
    };
  }

  static void paint(Graphics2D g, int which, int size, Color color) {
    g = (Graphics2D) g.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    double s = size / 24.0;
    g.scale(s, s);
    g.setColor(color);
    g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    switch (which) {
      case DASHBOARD -> {
        g.draw(new RoundRectangle2D.Double(3.5, 3.5, 7, 9, 2, 2));
        g.draw(new RoundRectangle2D.Double(13.5, 3.5, 7, 5, 2, 2));
        g.draw(new RoundRectangle2D.Double(13.5, 11.5, 7, 9, 2, 2));
        g.draw(new RoundRectangle2D.Double(3.5, 15.5, 7, 5, 2, 2));
      }
      case CHAT -> {
        Path2D p = new Path2D.Double();
        p.moveTo(4, 6.5);
        p.quadTo(4, 4, 6.5, 4);
        p.lineTo(17.5, 4);
        p.quadTo(20, 4, 20, 6.5);
        p.lineTo(20, 14);
        p.quadTo(20, 16.5, 17.5, 16.5);
        p.lineTo(10, 16.5);
        p.lineTo(6, 20);
        p.lineTo(6, 16.5);
        p.quadTo(4, 16.5, 4, 14);
        p.closePath();
        g.draw(p);
        g.draw(new Line2D.Double(8.5, 9, 15.5, 9));
        g.draw(new Line2D.Double(8.5, 12, 13, 12));
      }
      case SPARK -> {
        Path2D p = new Path2D.Double();
        p.moveTo(12, 3);
        p.curveTo(12.8, 8.5, 15.5, 11.2, 21, 12);
        p.curveTo(15.5, 12.8, 12.8, 15.5, 12, 21);
        p.curveTo(11.2, 15.5, 8.5, 12.8, 3, 12);
        p.curveTo(8.5, 11.2, 11.2, 8.5, 12, 3);
        p.closePath();
        g.draw(p);
      }
      case LEDGER -> {
        Path2D p = new Path2D.Double();
        p.moveTo(5, 3.5);
        p.lineTo(19, 3.5);
        p.lineTo(19, 20.5);
        p.lineTo(16.5, 19);
        p.lineTo(14, 20.5);
        p.lineTo(12, 19);
        p.lineTo(10, 20.5);
        p.lineTo(7.5, 19);
        p.lineTo(5, 20.5);
        p.closePath();
        g.draw(p);
        g.draw(new Line2D.Double(8.5, 8, 15.5, 8));
        g.draw(new Line2D.Double(8.5, 11.5, 15.5, 11.5));
        g.draw(new Line2D.Double(8.5, 15, 12.5, 15));
      }
      case PLAN, CALENDAR -> {
        g.draw(new RoundRectangle2D.Double(3.5, 5, 17, 15.5, 3, 3));
        g.draw(new Line2D.Double(3.5, 9.5, 20.5, 9.5));
        g.draw(new Line2D.Double(8, 3, 8, 6.5));
        g.draw(new Line2D.Double(16, 3, 16, 6.5));
        g.fill(new Ellipse2D.Double(7, 12.5, 2.4, 2.4));
        g.fill(new Ellipse2D.Double(11, 12.5, 2.4, 2.4));
        g.fill(new Ellipse2D.Double(15, 12.5, 2.4, 2.4));
        g.fill(new Ellipse2D.Double(7, 16, 2.4, 2.4));
      }
      case USER -> {
        g.draw(new Ellipse2D.Double(8, 3.5, 8, 8));
        g.draw(new Arc2D.Double(4, 13.5, 16, 14, 0, 180, Arc2D.OPEN));
      }
      case CLOSE -> {
        g.draw(new Line2D.Double(6, 6, 18, 18));
        g.draw(new Line2D.Double(18, 6, 6, 18));
      }
      case PLUS -> {
        g.draw(new Line2D.Double(12, 5, 12, 19));
        g.draw(new Line2D.Double(5, 12, 19, 12));
      }
      case MINUS -> g.draw(new Line2D.Double(5, 12, 19, 12));
      case CART -> {
        Path2D p = new Path2D.Double();
        p.moveTo(3, 4);
        p.lineTo(5.5, 4);
        p.lineTo(7.8, 15);
        p.lineTo(18, 15);
        p.lineTo(20.2, 7.5);
        p.lineTo(6.5, 7.5);
        g.draw(p);
        g.fill(new Ellipse2D.Double(7.6, 17.6, 2.8, 2.8));
        g.fill(new Ellipse2D.Double(15.6, 17.6, 2.8, 2.8));
      }
      case DOWNLOAD -> {
        g.draw(new Line2D.Double(12, 4, 12, 15));
        g.draw(new Line2D.Double(7.5, 10.5, 12, 15));
        g.draw(new Line2D.Double(16.5, 10.5, 12, 15));
        g.draw(new Line2D.Double(4.5, 19.5, 19.5, 19.5));
      }
      case SEARCH -> {
        g.draw(new Ellipse2D.Double(4.5, 4.5, 11, 11));
        g.draw(new Line2D.Double(14, 14, 19.5, 19.5));
      }
      case RESET -> {
        g.draw(new Arc2D.Double(4.5, 4.5, 15, 15, 100, 290, Arc2D.OPEN));
        g.draw(new Line2D.Double(9, 3.5, 10.6, 5.2));
        g.draw(new Line2D.Double(9, 7.2, 10.6, 5.2));
      }
      case CHEVRON -> {
        g.draw(new Line2D.Double(7, 9.5, 12, 14.5));
        g.draw(new Line2D.Double(12, 14.5, 17, 9.5));
      }
      case ARROW -> {
        g.draw(new Line2D.Double(5, 12, 19, 12));
        g.draw(new Line2D.Double(13.5, 6.5, 19, 12));
        g.draw(new Line2D.Double(13.5, 17.5, 19, 12));
      }
      case OPEN -> {
        g.draw(new Line2D.Double(7, 17, 17, 7));
        g.draw(new Line2D.Double(9, 7, 17, 7));
        g.draw(new Line2D.Double(17, 7, 17, 15));
      }
      case CHECK -> {
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(5.5, 12.5, 10, 17));
        g.draw(new Line2D.Double(10, 17, 18.5, 7.5));
      }
      case INFO -> {
        g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
        g.draw(new Line2D.Double(12, 11, 12, 16.5));
        g.fill(new Ellipse2D.Double(10.9, 7, 2.2, 2.2));
      }
      case ALERT -> {
        Path2D p = new Path2D.Double();
        p.moveTo(12, 3.5);
        p.lineTo(21, 19.5);
        p.lineTo(3, 19.5);
        p.closePath();
        g.draw(p);
        g.draw(new Line2D.Double(12, 9.5, 12, 13.5));
        g.fill(new Ellipse2D.Double(10.9, 15.5, 2.2, 2.2));
      }
      case SEND -> {
        Path2D p = new Path2D.Double();
        p.moveTo(4, 11.5);
        p.lineTo(20, 4);
        p.lineTo(13, 20);
        p.lineTo(11, 13);
        p.closePath();
        g.draw(p);
        g.draw(new Line2D.Double(11, 13, 20, 4));
      }
      case EDIT -> {
        Path2D p = new Path2D.Double();
        p.moveTo(4.5, 19.5);
        p.lineTo(5.5, 15);
        p.lineTo(15.5, 5);
        p.lineTo(19, 8.5);
        p.lineTo(9, 18.5);
        p.closePath();
        g.draw(p);
        g.draw(new Line2D.Double(13, 7.5, 16.5, 11));
      }
      case HISTORY -> {
        g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
        g.draw(new Line2D.Double(12, 7.5, 12, 12));
        g.draw(new Line2D.Double(12, 12, 15.5, 14));
      }
      case WALLET -> {
        g.draw(new RoundRectangle2D.Double(3.5, 6, 17, 13.5, 3, 3));
        g.draw(new Line2D.Double(6, 6, 15.5, 3.5));
        g.draw(new RoundRectangle2D.Double(14, 10.5, 6.5, 5, 2, 2));
      }
      case MENU -> {
        g.draw(new Line2D.Double(4.5, 7, 19.5, 7));
        g.draw(new Line2D.Double(4.5, 12, 19.5, 12));
        g.draw(new Line2D.Double(4.5, 17, 19.5, 17));
      }
      default -> {}
    }
    g.dispose();
  }

  /** A square, borderless icon button with a soft hover, such as a close or remove button. */
  static final class IconButton extends JButton {
    private final int which;
    private boolean hover;
    private Color color = Theme.MUTED;
    private int box = 36, glyph = 18;

    IconButton(int which, String tip, Runnable action) {
      this.which = which;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      setToolTipText(tip);
      getAccessibleContext().setAccessibleName(tip);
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

    IconButton sized(int box, int glyph) {
      this.box = box;
      this.glyph = glyph;
      return this;
    }

    IconButton tint(Color c) {
      color = c;
      return this;
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(box, box);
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
      int w = getWidth(), h = getHeight();
      if (Boolean.TRUE.equals(getClientProperty("solid"))) {
        g.setColor(!isEnabled() ? Theme.DISABLED_FILL : getModel().isPressed() ? Theme.PRIMARY_DOWN : hover ? Theme.PRIMARY_HOVER : Theme.PRIMARY);
        g.fillRoundRect(0, 0, w, h, 14, 14);
      } else if ((hover || getModel().isPressed()) && isEnabled()) {
        g.setColor(getModel().isPressed() ? Theme.BORDER : Theme.SUBTLE);
        g.fillRoundRect(1, 1, w - 2, h - 2, 10, 10);
      }
      if (isFocusOwner()) {
        g.setColor(Theme.RING);
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(1, 1, w - 3, h - 3, 10, 10);
      }
      g.translate((w - glyph) / 2, (h - glyph) / 2);
      Icons.paint(g, which, glyph, isEnabled() ? color : Theme.DISABLED);
      g.dispose();
    }
  }
}
