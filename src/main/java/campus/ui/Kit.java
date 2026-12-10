package campus.ui;

import static campus.ui.Style.*;

import java.awt.*;
import javax.swing.*;

/** Page-level building blocks shared by the four pages: the page header, stat cards and split rows. */
final class Kit {
  private Kit() {}

  // ---------------------------------------------------------------- page header

  /**
   * A small caption above a large page title, with the page's main actions on the right. When the
   * window is too narrow for both, the actions move below the title.
   */
  static final class PageHead extends JPanel {
    private final JLabel caption;
    private final JLabel title;
    private final JPanel actions;
    private int titleSize = 0;

    PageHead(String captionText, String titleText, Component... items) {
      super(null);
      setOpaque(false);
      setAlignmentX(Component.LEFT_ALIGNMENT);
      setName("page.hero");
      caption = label(captionText == null ? "" : captionText, 13, MEDIUM, MUTED);
      caption.setName("page.caption");
      title = label(titleText, 34, MEDIUM, INK);
      title.setName("page.title");
      title.getAccessibleContext().setAccessibleName(titleText);
      actions = buttons(items);
      actions.setName("page.actions");
      if (captionText != null && !captionText.isEmpty()) add(caption);
      add(title);
      if (items.length > 0) add(actions);
      sizeTitle(width());
    }

    JLabel caption() {
      return caption;
    }

    private int width() {
      int w = getWidth();
      if (w <= 0 && getParent() != null) w = getParent().getWidth() - getParent().getInsets().left - getParent().getInsets().right;
      return w;
    }

    private void sizeTitle(int w) {
      int size = w <= 0 ? 34 : w < 520 ? 26 : w < 900 ? 30 : 36;
      if (size != titleSize) {
        titleSize = size;
        title.setFont(sans(size, MEDIUM));
      }
    }

    private boolean stacked(int w) {
      if (actions.getParent() == null) return false;
      int left = Math.max(caption.getPreferredSize().width, title.getPreferredSize().width);
      return w > 0 && left + 24 + actions.getPreferredSize().width > w;
    }

    private int leftHeight() {
      int h = title.getPreferredSize().height;
      if (caption.getParent() != null) h += caption.getPreferredSize().height + 2;
      return h;
    }

    @Override
    public Dimension getPreferredSize() {
      int w = width();
      sizeTitle(w);
      int h = leftHeight();
      if (actions.getParent() != null) {
        if (stacked(w)) {
          actions.setSize(w, 10);
          h += 12 + actions.getPreferredSize().height;
        } else h = Math.max(h, actions.getPreferredSize().height);
      }
      return new Dimension(Math.max(1, w), h);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    public void doLayout() {
      int w = getWidth();
      int before = titleSize;
      sizeTitle(w);
      if (before != titleSize) SwingUtilities.invokeLater(this::revalidate);
      int y = 0;
      if (caption.getParent() != null) {
        Dimension c = caption.getPreferredSize();
        caption.setBounds(0, 0, Math.min(w, c.width), c.height);
        y = c.height + 2;
      }
      Dimension t = title.getPreferredSize();
      title.setBounds(0, y, Math.min(w, t.width), t.height);
      if (actions.getParent() != null) {
        if (stacked(w)) {
          actions.setSize(w, 10);
          int ah = actions.getPreferredSize().height;
          actions.setBounds(0, y + t.height + 12, w, ah);
        } else {
          Dimension a = actions.getPreferredSize();
          int bottom = y + t.height;
          actions.setBounds(w - a.width, Math.max(0, bottom - a.height), a.width, a.height);
        }
      }
    }
  }

  static PageHead pageHead(String caption, String title, Component... actions) {
    return new PageHead(caption, title, actions);
  }

  // ---------------------------------------------------------------- stat card

  /** One small figure in a stat card's footer: a value with a caption under it. */
  record Stat(String value, String caption) {}

  /**
   * A stat card in the dashboard style: icon and title with an open arrow, a large figure, two
   * small figures beneath it, and an optional chart strip at the bottom.
   */
  static Style.Card stat(
      int icon, String title, Runnable open, String openTip, JComponent figure, Stat left, Stat right, JComponent viz) {
    Style.Card c = new Style.Card(CARD, RULE, 16, 18, true);
    JPanel head = new JPanel(new BorderLayout(8, 0));
    head.setOpaque(false);
    JLabel t = label(title, 14, MEDIUM, Theme.TAB_TEXT);
    t.setIcon(Icons.icon(icon, 16, MUTED));
    t.setIconTextGap(8);
    t.setMinimumSize(new Dimension(20, t.getPreferredSize().height));
    head.add(t, BorderLayout.CENTER);
    if (open != null) {
      Icons.IconButton go = new Icons.IconButton(Icons.OPEN, openTip, open).sized(28, 16);
      head.add(go, BorderLayout.EAST);
    } else head.add(Box.createVerticalStrut(28), BorderLayout.EAST);
    head.setAlignmentX(Component.LEFT_ALIGNMENT);
    head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
    c.put(head);
    c.gap(10);
    if (figure != null) {
      c.put(figure);
      c.gap(10);
    }
    if (left != null || right != null) {
      JPanel row = new JPanel(new GridLayout(1, right == null ? 1 : 2, 12, 0));
      row.setOpaque(false);
      row.add(statCell(left, SwingConstants.LEFT));
      if (right != null) row.add(statCell(right, SwingConstants.RIGHT));
      row.setAlignmentX(Component.LEFT_ALIGNMENT);
      row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
      c.put(row);
    }
    if (viz != null) {
      c.gap(10);
      viz.setAlignmentX(Component.LEFT_ALIGNMENT);
      c.put(viz);
    }
    return c;
  }

  private static JComponent statCell(Stat s, int align) {
    Col cell = new Col();
    if (s == null) return cell;
    JLabel v = label(s.value(), 14, Font.BOLD, INK);
    JLabel k = label(s.caption(), 12, MUTED);
    v.setHorizontalAlignment(align);
    k.setHorizontalAlignment(align);
    float x = align == SwingConstants.RIGHT ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
    v.setAlignmentX(x);
    k.setAlignmentX(x);
    v.setMaximumSize(new Dimension(Integer.MAX_VALUE, v.getPreferredSize().height));
    k.setMaximumSize(new Dimension(Integer.MAX_VALUE, k.getPreferredSize().height));
    v.setMinimumSize(new Dimension(10, v.getPreferredSize().height));
    k.setMinimumSize(new Dimension(10, k.getPreferredSize().height));
    cell.add(v);
    cell.add(Box.createVerticalStrut(2));
    cell.add(k);
    return cell;
  }

  // ---------------------------------------------------------------- split row

  /**
   * A main column with a fixed-width side column beside it on wide windows, stacked under it on
   * narrow ones. Both columns share the taller one's height when side by side.
   */
  static JPanel split(JComponent main, JComponent side, int sideWidth, int minMain, int gap) {
    JPanel p =
        new JPanel(null) {
          private int lastStacked = -1;

          private boolean stacked(int w) {
            return w > 0 && w < minMain + gap + sideWidth;
          }

          private int width() {
            int w = getWidth();
            if (w <= 0 && getParent() != null)
              w = getParent().getWidth() - getParent().getInsets().left - getParent().getInsets().right;
            return w;
          }

          private int heightAt(JComponent c, int w) {
            c.setSize(w, 10);
            invalidateTree(c);
            c.validate();
            return c.getPreferredSize().height;
          }

          @Override
          public Dimension getPreferredSize() {
            int w = width();
            if (w <= 0) return new Dimension(1, Math.max(main.getPreferredSize().height, side.getPreferredSize().height));
            if (stacked(w)) return new Dimension(w, heightAt(main, w) + gap + heightAt(side, w));
            int mw = w - gap - sideWidth;
            return new Dimension(w, Math.max(heightAt(main, mw), heightAt(side, sideWidth)));
          }

          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }

          @Override
          public void doLayout() {
            int w = getWidth();
            boolean st = stacked(w);
            if (lastStacked != (st ? 1 : 0)) {
              boolean first = lastStacked < 0;
              lastStacked = st ? 1 : 0;
              if (!first) SwingUtilities.invokeLater(() -> { invalidateTree(this); revalidate(); });
            }
            if (st) {
              int mh = heightAt(main, w);
              main.setBounds(0, 0, w, mh);
              side.setBounds(0, mh + gap, w, heightAt(side, w));
            } else {
              int mw = w - gap - sideWidth;
              int h = getHeight();
              main.setBounds(0, 0, mw, Math.max(heightAt(main, mw), 0));
              side.setBounds(mw + gap, 0, sideWidth, h);
            }
          }
        };
    p.setOpaque(false);
    p.setAlignmentX(Component.LEFT_ALIGNMENT);
    p.add(main);
    p.add(side);
    return p;
  }
}
