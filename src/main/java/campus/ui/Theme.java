package campus.ui;

import java.awt.Color;

/** Design tokens for the light fintech look (alabaster canvas, white cards, sky-cyan accents). */
public final class Theme {
  private Theme() {}

  /** Page canvas, cool alabaster mist #F4F6F8. */
  public static final Color CANVAS = new Color(0xF4, 0xF6, 0xF8);
  /** Floating cards and inputs, #FFFFFF. */
  public static final Color SURFACE = Color.WHITE;
  /** One-pixel card borders, #E5EAF0, and the stronger outline for controls, #CBD5E1. */
  public static final Color BORDER = new Color(0xE5, 0xEA, 0xF0);

  public static final Color OUTLINE = new Color(0xCB, 0xD5, 0xE1);
  /** Headings and primary text, obsidian #0F172A. */
  public static final Color TEXT = new Color(0x0F, 0x17, 0x2A);
  /** Secondary labels, slate #64748B, and inactive tab text, #475569. */
  public static final Color MUTED = new Color(0x64, 0x74, 0x8B);

  public static final Color TAB_TEXT = new Color(0x47, 0x55, 0x69);
  /** Sky-cyan primary pill fill #0EA5E9 with hover and pressed shades. */
  public static final Color PRIMARY = new Color(0x0E, 0xA5, 0xE9);

  public static final Color PRIMARY_HOVER = new Color(0x09, 0x93, 0xD4);
  public static final Color PRIMARY_DOWN = new Color(0x02, 0x84, 0xC7);
  /** Brand tile in the header. */
  public static final Color BRAND = PRIMARY;
  /** Soft ice-blue fills (active tab, banners, selected dates) and their text and line. */
  public static final Color ICE = new Color(0xE8, 0xF6, 0xFC), ICE_TEXT = new Color(0x02, 0x84, 0xC7), ICE_LINE = new Color(0xB9, 0xE3, 0xF5);
  /** Hover tint, #F1F5F9. */
  public static final Color SUBTLE = new Color(0xF1, 0xF5, 0xF9);
  /** Disabled text and fills. */
  public static final Color DISABLED = new Color(0x94, 0xA3, 0xB8);

  public static final Color DISABLED_FILL = new Color(0xCB, 0xD5, 0xE1);
  /** Focus ring, 1.5px, and today's circle. */
  public static final Color RING = PRIMARY;

  /** Status: under budget or open (emerald). */
  public static final Color OK_BG = new Color(0xDC, 0xFC, 0xE7), OK_FG = new Color(0x15, 0x80, 0x3D), OK_LINE = new Color(0xBB, 0xF7, 0xD0);
  /** Status: unverified hours (amber). */
  public static final Color WARN_BG = new Color(0xFE, 0xF3, 0xC7), WARN_FG = new Color(0xB4, 0x53, 0x09), WARN_LINE = new Color(0xFD, 0xE6, 0x8A);
  /** Status: information, such as the trip (ice blue). */
  public static final Color INFO_BG = ICE, INFO_FG = ICE_TEXT, INFO_LINE = ICE_LINE;
  /** Status: over the cap and errors (rose). */
  public static final Color BAD_BG = new Color(0xFE, 0xE2, 0xE2), BAD_FG = new Color(0xB9, 0x1C, 0x1C), BAD_LINE = new Color(0xFE, 0xCA, 0xCA);

  public static void install() {
    Style.install();
  }
}
