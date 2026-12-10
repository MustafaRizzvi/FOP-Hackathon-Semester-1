package campus.ui;

import static campus.ui.Style.*;

import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * A short confirmation at the bottom of the window that fades on its own, with an optional action
 * such as "Open". It never blocks: the student can keep working while it shows.
 */
final class Toast extends JPanel {
  private static Toast current;
  private final Timer timer;

  private Toast(String title, String message, boolean bad, String actionText, Runnable action) {
    super(new BorderLayout(12, 0));
    setOpaque(false);
    setName("toast");
    setBorder(new EmptyBorder(12, 16, 12, 12));
    JLabel icon = new JLabel(Icons.icon(bad ? Icons.ALERT : Icons.CHECK, 20, bad ? new Color(0xFD, 0xA2, 0x9B) : new Color(0x75, 0xE0, 0xA7)));
    icon.setVerticalAlignment(SwingConstants.TOP);
    add(icon, BorderLayout.WEST);
    Col words = new Col();
    JLabel t = label(title, 14, Font.BOLD, Color.WHITE);
    t.setName("toast.title");
    words.put(t);
    if (message != null && !message.isBlank()) {
      words.gap(2);
      Wrap m = new Wrap(message, 13, Font.PLAIN, new Color(0xD0, 0xD5, 0xDD));
      m.setName("toast.message");
      words.put(m);
    }
    add(words);
    JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
    east.setOpaque(false);
    if (action != null) {
      JButton act = new JButton(actionText);
      act.setName("toast.action");
      act.setFont(sans(13, Font.BOLD));
      act.setForeground(new Color(0x9E, 0xC5, 0xFE));
      act.setContentAreaFilled(false);
      act.setBorderPainted(false);
      act.setFocusPainted(false);
      act.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      act.addActionListener(
          e -> {
            dismiss();
            action.run();
          });
      east.add(act);
    }
    Icons.IconButton close = new Icons.IconButton(Icons.CLOSE, "Dismiss", this::dismiss).sized(28, 14).tint(new Color(0xD0, 0xD5, 0xDD));
    east.add(close);
    add(east, BorderLayout.EAST);
    timer = new Timer(action != null ? 9000 : 5000, e -> dismiss());
    timer.setRepeats(false);
    addMouseListener(
        new MouseAdapter() {
          @Override
          public void mouseEntered(MouseEvent e) {
            timer.stop();
          }

          @Override
          public void mouseExited(MouseEvent e) {
            timer.restart();
          }
        });
  }

  static void show(Component anchor, String title, String message) {
    show(anchor, title, message, false, null, null);
  }

  static void error(Component anchor, String title, String message) {
    show(anchor, title, message, true, null, null);
  }

  static void show(Component anchor, String title, String message, boolean bad, String actionText, Runnable action) {
    JRootPane root = anchor instanceof RootPaneContainer rc ? rc.getRootPane() : SwingUtilities.getRootPane(anchor);
    if (root == null) return;
    if (current != null) current.dismiss();
    Toast t = new Toast(title, message, bad, actionText, action);
    current = t;
    JLayeredPane layers = root.getLayeredPane();
    layers.add(t, JLayeredPane.POPUP_LAYER);
    t.place(layers);
    layers.addComponentListener(
        new ComponentAdapter() {
          @Override
          public void componentResized(ComponentEvent e) {
            if (t.getParent() != null) t.place(layers);
          }
        });
    t.timer.start();
    layers.repaint();
  }

  /** The toast showing now, or null. For checks. */
  static Toast current() {
    return current;
  }

  String text() {
    StringBuilder s = new StringBuilder();
    collect(this, s);
    return s.toString();
  }

  private static void collect(Component c, StringBuilder s) {
    if (c instanceof JLabel l && l.getText() != null) s.append(l.getText()).append('\n');
    if (c instanceof javax.swing.text.JTextComponent t) s.append(t.getText()).append('\n');
    if (c instanceof Container k) for (Component x : k.getComponents()) collect(x, s);
  }

  private void place(JLayeredPane layers) {
    int lw = layers.getWidth(), lh = layers.getHeight();
    int w = Math.min(480, lw - 24);
    setSize(w, 10);
    invalidateTree(this);
    validate();
    int h = getPreferredSize().height;
    setBounds((lw - w) / 2, lh - h - (lw < PHONE ? 84 : 24), w, h);
    invalidateTree(this);
    validate();
  }

  void dismiss() {
    timer.stop();
    Container p = getParent();
    if (p != null) {
      p.remove(this);
      p.repaint();
    }
    if (current == this) current = null;
  }

  @Override
  protected void paintComponent(Graphics gr) {
    Graphics2D g = (Graphics2D) gr.create();
    smooth(g);
    g.setColor(new Color(16, 24, 40, 40));
    g.fillRoundRect(0, 2, getWidth(), getHeight() - 1, 14, 14);
    g.setColor(new Color(0x10, 0x18, 0x28));
    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 3, 14, 14);
    g.dispose();
  }
}
