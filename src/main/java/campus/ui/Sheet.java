package campus.ui;

import static campus.ui.Style.*;

import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;

/**
 * A panel that opens inside the main window instead of a separate window. On a wide window it
 * slides in as a drawer on the right; on a narrow one it fills the window. A {@link Kind#DIALOG}
 * sheet is a small centred card for confirmations.
 *
 * <p>{@link #showModal()} blocks the caller the way a modal dialog does (through a secondary event
 * loop), so code that asks "did the student confirm?" reads the same as before, while everything
 * stays in one window.
 */
final class Sheet extends JPanel {
  enum Kind {
    DRAWER,
    DIALOG
  }

  private static final List<Sheet> OPEN = new ArrayList<>();

  final Kind kind;
  final String title;
  private final Page body = new Page();
  private final JPanel footer = new JPanel(new WrapLayout(FlowLayout.RIGHT, 8, 8));
  private final JScrollPane scroller;
  private final JLabel heading;
  private final Wrap subtitle;
  private final Icons.IconButton closeX;
  private Scrim scrim;
  private SecondaryLoop loop;
  private JButton previousDefault, defaultButton;
  private boolean cancellable = true, closed;
  private Runnable onCancel = () -> {};
  private Runnable onClose = () -> {};
  private Component focusFirst;

  Sheet(String title, String sub) {
    this(title, sub, Kind.DRAWER);
  }

  Sheet(String title, String sub, Kind kind) {
    super(new BorderLayout());
    this.kind = kind;
    this.title = title;
    setName("sheet");
    setOpaque(false);
    getAccessibleContext().setAccessibleName(title);
    setFocusCycleRoot(true);
    setFocusTraversalPolicy(new LayoutFocusTraversalPolicy());

    JPanel head = new JPanel(new BorderLayout(12, 0));
    head.setOpaque(false);
    head.setBorder(new EmptyBorder(18, 22, 12, 14));
    Col words = new Col();
    heading = label(title, 18, Font.BOLD, INK);
    heading.setName("sheet.title");
    words.put(heading);
    subtitle = note(sub == null ? "" : sub);
    subtitle.setVisible(sub != null && !sub.isBlank());
    if (subtitle.isVisible()) {
      words.gap(4);
      words.put(subtitle);
    }
    head.add(words);
    closeX = new Icons.IconButton(Icons.CLOSE, "Close (Esc)", this::cancel);
    closeX.setName("sheet.close");
    JPanel xWrap = new JPanel(new BorderLayout());
    xWrap.setOpaque(false);
    xWrap.add(closeX, BorderLayout.NORTH);
    head.add(xWrap, BorderLayout.EAST);
    add(head, BorderLayout.NORTH);

    body.setOpaque(false);
    body.setBackground(CARD);
    body.startAtTop = true;
    body.maxContent = 4000;
    body.setBorder(new EmptyBorder(2, 22, 18, 22));
    scroller = scroll(body);
    scroller.getViewport().setBackground(CARD);
    scroller.setOpaque(false);
    add(scroller, BorderLayout.CENTER);

    footer.setOpaque(true);
    footer.setBackground(CARD);
    footer.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(6, 14, 6, 14)));
    footer.setVisible(false);
    add(footer, BorderLayout.SOUTH);

    getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ESCAPE"), "sheet.cancel");
    getActionMap()
        .put(
            "sheet.cancel",
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                cancel();
              }
            });
  }

  /** Replaces the scrolling body with a component that manages its own space, such as a table. */
  Sheet fill(JComponent c) {
    remove(scroller);
    JPanel holder = new JPanel(new BorderLayout());
    holder.setOpaque(false);
    holder.setBorder(new EmptyBorder(0, 22, 14, 22));
    holder.add(c);
    add(holder, BorderLayout.CENTER);
    return this;
  }

  /** The scrolling content area. */
  Page body() {
    return body;
  }

  Sheet put(JComponent c) {
    body.put(c);
    return this;
  }

  Sheet gap(int n) {
    body.gap(n);
    return this;
  }

  /** Buttons along the bottom, right-aligned. The last primary button becomes the default. */
  Sheet actions(Component... buttons) {
    footer.removeAll();
    for (Component b : buttons) {
      footer.add(b);
      if (b instanceof Btn btn && btn.kind == Style.Kind.PRIMARY) defaultButton = btn;
    }
    footer.setVisible(buttons.length > 0);
    return this;
  }

  void setDefault(JButton b) {
    defaultButton = b;
    JRootPane root = getRootPane();
    if (root != null && scrim != null) root.setDefaultButton(b);
  }

  void setSubtitle(String text) {
    subtitle.setText(text);
  }

  /** Whether Esc, the close button and a backdrop click may dismiss the sheet. */
  void setCancellable(boolean on) {
    cancellable = on;
    closeX.setEnabled(on);
  }

  void onCancel(Runnable r) {
    onCancel = r;
  }

  void onClose(Runnable r) {
    onClose = r;
  }

  void focusFirst(Component c) {
    focusFirst = c;
  }

  boolean isClosed() {
    return closed;
  }

  void cancel() {
    if (!cancellable || closed) return;
    onCancel.run();
    close();
  }

  /** Removes the sheet and releases {@link #showModal()}. */
  void close() {
    if (closed) return;
    closed = true;
    OPEN.remove(this);
    if (scrim != null) {
      JLayeredPane layers = (JLayeredPane) scrim.getParent();
      JRootPane root = SwingUtilities.getRootPane(scrim);
      if (layers != null) {
        layers.remove(scrim);
        layers.repaint();
      }
      if (root != null && root.getDefaultButton() == defaultButton) root.setDefaultButton(previousDefault);
    }
    onClose.run();
    if (loop != null) loop.exit();
  }

  /** True while any sheet is open in the window that holds {@code c}. */
  static boolean openIn(Component c) {
    JRootPane root = c instanceof JRootPane r ? r : SwingUtilities.getRootPane(c);
    for (Sheet s : OPEN) if (SwingUtilities.getRootPane(s) == root) return true;
    return false;
  }

  /** The topmost open sheet in the window that holds {@code c}, or null. */
  static Sheet top(Component c) {
    JRootPane root = c instanceof JRootPane r ? r : SwingUtilities.getRootPane(c);
    for (int i = OPEN.size() - 1; i >= 0; i--)
      if (SwingUtilities.getRootPane(OPEN.get(i)) == root) return OPEN.get(i);
    return null;
  }

  static List<Sheet> all() {
    return List.copyOf(OPEN);
  }

  /** Shows the sheet over the window that holds {@code anchor} and returns at once. */
  void show(Component anchor) {
    JRootPane root =
        anchor instanceof JRootPane r
            ? r
            : anchor instanceof RootPaneContainer rc ? rc.getRootPane() : SwingUtilities.getRootPane(anchor);
    if (root == null) throw new IllegalStateException("A sheet needs a window to open in.");
    JLayeredPane layers = root.getLayeredPane();
    scrim = new Scrim();
    scrim.add(this);
    int depth = 0;
    for (Sheet s : OPEN) if (SwingUtilities.getRootPane(s) == root) depth++;
    layers.add(scrim, Integer.valueOf(JLayeredPane.MODAL_LAYER + depth));
    scrim.setBounds(0, 0, layers.getWidth(), layers.getHeight());
    OPEN.add(this);
    previousDefault = root.getDefaultButton();
    if (defaultButton != null) root.setDefaultButton(defaultButton);
    scrim.doLayout();
    invalidateTree(scrim);
    scrim.validate();
    layers.repaint();
    SwingUtilities.invokeLater(
        () -> {
          invalidateTree(scrim);
          scrim.validate();
          Component f = focusFirst;
          if (f == null) f = getFocusTraversalPolicy().getFirstComponent(this);
          if (f == null) f = closeX;
          f.requestFocusInWindow();
        });
  }

  /** Shows the sheet and waits, keeping the window responsive, until it closes. */
  void showModal(Component anchor) {
    show(anchor);
    if (!SwingUtilities.isEventDispatchThread()) return;
    loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
    if (!closed) loop.enter();
  }

  // ---------------------------------------------------------------- painting

  @Override
  protected void paintComponent(Graphics gr) {
    Graphics2D g = (Graphics2D) gr.create();
    smooth(g);
    int w = getWidth(), h = getHeight();
    boolean full = scrim != null && (w >= scrim.getWidth() - 1);
    int arc = kind == Kind.DIALOG ? 16 : full ? 0 : 0;
    g.setColor(CARD);
    if (arc == 0) g.fillRect(0, 0, w, h);
    else g.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
    g.setColor(RULE);
    if (kind == Kind.DIALOG) g.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
    else if (!full) g.drawLine(0, 0, 0, h);
    g.dispose();
  }

  /** The dimmed backdrop. It swallows clicks so the page underneath cannot be used. */
  private final class Scrim extends JPanel {
    Scrim() {
      super(null);
      setOpaque(false);
      setName("sheet.scrim");
      MouseAdapter swallow =
          new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
              if (kind == Kind.DIALOG && !Sheet.this.getBounds().contains(e.getPoint())) cancel();
            }
          };
      addMouseListener(swallow);
      addMouseMotionListener(new MouseMotionAdapter() {});
      addMouseWheelListener(e -> {});
      addComponentListener(
          new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
              doLayout();
              invalidateTree(Sheet.this);
              validate();
            }
          });
    }

    @Override
    public void addNotify() {
      super.addNotify();
      Container parent = getParent();
      if (parent != null)
        parent.addComponentListener(
            new ComponentAdapter() {
              @Override
              public void componentResized(ComponentEvent e) {
                if (getParent() != null) setBounds(0, 0, getParent().getWidth(), getParent().getHeight());
              }
            });
    }

    @Override
    public void doLayout() {
      int w = getWidth(), h = getHeight();
      if (kind == Kind.DIALOG) {
        int sw = Math.min(460, w - 32);
        Sheet.this.setSize(sw, 10);
        invalidateTree(Sheet.this);
        Sheet.this.validate();
        int ph = Sheet.this.getPreferredSize().height;
        int bodyH = body.getPreferredSize().height;
        int sh = Math.min(h - 48, Math.max(ph, bodyH + 140));
        Sheet.this.setBounds((w - sw) / 2, Math.max(24, (h - sh) / 2), sw, sh);
      } else if (w < 760) {
        Sheet.this.setBounds(0, 0, w, h);
      } else {
        int sw = Math.max(460, Math.min(620, (int) (w * 0.46)));
        Sheet.this.setBounds(w - sw, 0, sw, h);
      }
    }

    @Override
    protected void paintComponent(Graphics g) {
      g.setColor(new Color(16, 24, 40, 96));
      g.fillRect(0, 0, getWidth(), getHeight());
    }
  }
}
