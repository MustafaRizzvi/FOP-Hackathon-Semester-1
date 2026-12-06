package campus.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * The Universiti Malaya logo for the header, scaled to a fixed height with bicubic smoothing. When
 * the image cannot be found or read, a painted crest stands in so nothing fails.
 */
final class LogoView extends JLabel {
  static final int HEIGHT = 28;
  private static final String NAME = "img-logo-UM.png";
  private final BufferedImage image;

  LogoView() {
    this(load());
  }

  /** For tests: use this image, or the fallback crest when null. */
  LogoView(BufferedImage image) {
    this.image = image;
    setOpaque(false);
    setName("top.logo");
    getAccessibleContext().setAccessibleName("Universiti Malaya");
    setToolTipText("Universiti Malaya");
    setPreferredSize(new Dimension(width(), HEIGHT));
  }

  boolean usingImage() {
    return image != null;
  }

  private int width() {
    return image == null
        ? 28 + 8 + 74
        : Math.max(1, (int) Math.round(image.getWidth() * (double) HEIGHT / image.getHeight()));
  }

  @Override
  public Dimension getMinimumSize() {
    return getPreferredSize();
  }

  @Override
  public Dimension getMaximumSize() {
    return getPreferredSize();
  }

  /** Looks in src/main/resources/campus/ui, then assets, then on the classpath. */
  static BufferedImage load() {
    Path[] files = {
      Path.of("src", "main", "resources", "campus", "ui", NAME), Path.of("assets", NAME)
    };
    for (Path p : files) {
      if (Files.isRegularFile(p)) {
        try (InputStream in = Files.newInputStream(p)) {
          BufferedImage img = ImageIO.read(in);
          if (img != null) return img;
        } catch (IOException ignored) {
        }
      }
    }
    try (InputStream in = LogoView.class.getResourceAsStream("/campus/ui/" + NAME)) {
      if (in != null) return ImageIO.read(in);
    } catch (IOException ignored) {
    }
    return null;
  }

  @Override
  protected void paintComponent(Graphics gr) {
    Graphics2D g = (Graphics2D) gr.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    if (image != null) {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(scaled(), 0, 0, null);
    } else crest(g);
    g.dispose();
  }

  /** Halves repeatedly before the last step so a large source stays crisp. */
  private BufferedImage scaled() {
    int w = width(), h = HEIGHT;
    BufferedImage cur = image;
    int cw = cur.getWidth(), ch = cur.getHeight();
    while (cw / 2 >= w && ch / 2 >= h) {
      cw /= 2;
      ch /= 2;
      cur = step(cur, cw, ch);
    }
    return step(cur, w, h);
  }

  private static BufferedImage step(BufferedImage src, int w, int h) {
    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.drawImage(src, 0, 0, w, h, null);
    g.dispose();
    return out;
  }

  /** A simple shield with "UM" and the name beside it. */
  private void crest(Graphics2D g) {
    int s = HEIGHT;
    Polygon shield = new Polygon();
    shield.addPoint(1, 2);
    shield.addPoint(s - 1, 2);
    shield.addPoint(s - 1, s / 2 + 2);
    shield.addPoint(s / 2, s - 1);
    shield.addPoint(1, s / 2 + 2);
    g.setColor(new Color(0x1E, 0x3A, 0x8A));
    g.fillPolygon(shield);
    g.setColor(new Color(0xFA, 0xCC, 0x15));
    g.setStroke(new BasicStroke(1.5f));
    g.drawPolygon(shield);
    g.setFont(Style.sans(11, Font.BOLD));
    FontMetrics fm = g.getFontMetrics();
    g.drawString("UM", (s - fm.stringWidth("UM")) / 2, 2 + (s / 2 + fm.getAscent()) / 2 + 1);
    g.setFont(Style.sans(10, Font.BOLD));
    g.setColor(new Color(0x1E, 0x3A, 0x8A));
    FontMetrics f2 = g.getFontMetrics();
    g.drawString("UNIVERSITI", s + 8, s / 2 - 1);
    g.drawString("MALAYA", s + 8, s / 2 + f2.getAscent() - 1);
  }
}
