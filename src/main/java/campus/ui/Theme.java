package campus.ui;

import java.awt.Color;

/**
 * Design tokens. A quiet light-grey canvas, white rounded cards with hairline borders, near-black
 * text and actions, and one fresh mint accent used only as a fill behind dark text (mint is far too
 * light to be read as text on white). Status colours follow the usual good / warning / critical
 * convention and always travel with a label.
 */
public final class Theme {
  private Theme() {}

  /** Page canvas #F3F4F2. */
  public static final Color CANVAS = new Color(0xF3, 0xF4, 0xF2);
  /** Cards, inputs and bars. */
  public static final Color SURFACE = Color.WHITE;
  /** Hairline card borders and dividers. */
  public static final Color BORDER = new Color(0xE6, 0xE7, 0xE4);
  /** Stronger outline for controls. */
  public static final Color OUTLINE = new Color(0xD4, 0xD6, 0xD1);
  /** Headings and primary text. */
  public static final Color TEXT = new Color(0x12, 0x14, 0x11);
  /** Secondary text, 5.3:1 on white. */
  public static final Color MUTED = new Color(0x66, 0x6B, 0x63);
  /** Navigation text. */
  public static final Color TAB_TEXT = new Color(0x3A, 0x3E, 0x38);
  /** Primary actions are near-black, with hover and pressed shades. */
  public static final Color PRIMARY = new Color(0x14, 0x16, 0x13);
  public static final Color PRIMARY_HOVER = new Color(0x2E, 0x31, 0x2C);
  public static final Color PRIMARY_DOWN = new Color(0x00, 0x00, 0x00);
  public static final Color BRAND = PRIMARY;
  /** The mint accent: a fill for highlights, never text. */
  public static final Color MINT = new Color(0x9C, 0xEF, 0xAE);
  /** Soft mint for selected items, info banners and planned dates; dark text on top. */
  public static final Color ICE = new Color(0xEA, 0xFA, 0xED),
      ICE_TEXT = new Color(0x13, 0x6B, 0x33),
      ICE_LINE = new Color(0xB7, 0xEB, 0xC3);
  /** Hover tint. */
  public static final Color SUBTLE = new Color(0xF1, 0xF2, 0xEF);
  public static final Color DISABLED = new Color(0x9B, 0x9F, 0x98);
  public static final Color DISABLED_FILL = new Color(0xD4, 0xD6, 0xD1);
  public static final Color RING = new Color(0x14, 0x16, 0x13, 0x80);

  public static final Color OK_BG = new Color(0xEA, 0xFA, 0xED), OK_FG = new Color(0x13, 0x6B, 0x33), OK_LINE = new Color(0xB7, 0xEB, 0xC3);
  public static final Color WARN_BG = new Color(0xFF, 0xF8, 0xE6), WARN_FG = new Color(0x9A, 0x4A, 0x06), WARN_LINE = new Color(0xF8, 0xDC, 0x8E);
  public static final Color INFO_BG = new Color(0xF1, 0xF2, 0xEF), INFO_FG = TEXT, INFO_LINE = BORDER;
  public static final Color BAD_BG = new Color(0xFE, 0xF3, 0xF2), BAD_FG = new Color(0xB4, 0x23, 0x18), BAD_LINE = new Color(0xFE, 0xCD, 0xCA);

  /**
   * Chart series, in fixed order: food, rent, transport, other. Checked with the dataviz palette
   * validator (lightness, chroma, colour-blind and normal-vision separation all pass); every chart
   * labels its series in text as well.
   */
  public static final Color SERIES_FOOD = new Color(0x22, 0xA3, 0x5A),
      SERIES_RENT = new Color(0x5B, 0x5F, 0xD9),
      SERIES_TRANSPORT = new Color(0xE5, 0x66, 0x3A),
      SERIES_OTHER = new Color(0xD9, 0xA5, 0x20);
  /** Unspent track, inactive ticks and chart gridlines. */
  public static final Color TRACK = new Color(0xE7, 0xE8, 0xE5), GRID = new Color(0xEE, 0xEF, 0xEC);

  public static void install() {
    Style.install();
  }
}
