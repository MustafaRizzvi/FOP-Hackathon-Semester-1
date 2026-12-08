package campus.ai;

import java.util.Arrays;

/** Small strict JSON reader. Object keys and child values are held in parallel arrays. */
final class Json {
  final char kind;
  final String text;
  private String[] names = new String[4];
  private Json[] children = new Json[4];
  private int count;

  private Json(char kind, String text) {
    this.kind = kind;
    this.text = text;
  }

  int size() {
    return count;
  }

  boolean has(String key) {
    if (kind != '{') return false;
    for (int i = 0; i < count; i++) if (key.equals(names[i])) return true;
    return false;
  }

  boolean hasExactlyFields(String[] expected) {
    if (kind != '{' || expected == null || count != expected.length) return false;
    for (int i = 0; i < expected.length; i++) if (!has(expected[i])) return false;
    return true;
  }

  Json at(int i) {
    if (i < 0 || i >= count) throw bad();
    return children[i];
  }

  Json get(String key) {
    for (int i = 0; i < count; i++) if (key.equals(names[i])) return children[i];
    throw bad();
  }

  String string() {
    if (kind != '"') throw bad();
    return text;
  }

  private void add(String key, Json value) {
    for (int i = 0; key != null && i < count; i++) if (key.equals(names[i])) throw bad();
    if (count == children.length) {
      names = Arrays.copyOf(names, count * 2);
      children = Arrays.copyOf(children, count * 2);
    }
    names[count] = key;
    children[count++] = value;
  }

  private static IllegalArgumentException bad() {
    return new IllegalArgumentException("Unexpected JSON structure.");
  }

  static Json read(String input) {
    if (input == null || input.length() > 131072) throw bad();
    Reader r = new Reader(input);
    Json value = r.value(0);
    r.space();
    if (r.pos != input.length()) throw bad();
    return value;
  }

  static String quote(String value) {
    StringBuilder b = new StringBuilder("\"");
    for (char c : value.toCharArray()) {
      switch (c) {
        case '"', '\\' -> b.append('\\').append(c);
        case '\n' -> b.append("\\n");
        case '\r' -> b.append("\\r");
        case '\t' -> b.append("\\t");
        default -> {
          if (c < 32) b.append(String.format("\\u%04x", (int) c));
          else b.append(c);
        }
      }
    }
    return b.append('"').toString();
  }

  private static final class Reader {
    final String s;
    int pos;

    Reader(String s) {
      this.s = s;
    }

    void space() {
      while (pos < s.length() && " \n\r\t".indexOf(s.charAt(pos)) >= 0) pos++;
    }

    boolean take(char c) {
      space();
      if (pos < s.length() && s.charAt(pos) == c) {
        pos++;
        return true;
      }
      return false;
    }

    String string() {
      if (!take('"')) throw bad();
      StringBuilder b = new StringBuilder();
      while (pos < s.length()) {
        char c = s.charAt(pos++);
        if (c == '"') return b.toString();
        if (c < 32) throw bad();
        if (c != '\\') {
          b.append(c);
          continue;
        }
        if (pos == s.length()) throw bad();
        switch (c = s.charAt(pos++)) {
          case '"', '\\', '/' -> b.append(c);
          case 'b' -> b.append('\b');
          case 'f' -> b.append('\f');
          case 'n' -> b.append('\n');
          case 'r' -> b.append('\r');
          case 't' -> b.append('\t');
          case 'u' -> {
            if (pos + 4 > s.length() || !s.substring(pos, pos + 4).matches("[0-9a-fA-F]{4}"))
              throw bad();
            b.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
            pos += 4;
          }
          default -> throw bad();
        }
      }
      throw bad();
    }

    Json value(int depth) {
      space();
      if (depth > 32 || pos >= s.length()) throw bad();
      char c = s.charAt(pos);
      if (c == '"') return new Json(c, string());
      if (c == '{' || c == '[') {
        pos++;
        char end = c == '{' ? '}' : ']';
        Json node = new Json(c, null);
        if (take(end)) return node;
        do {
          String key = null;
          if (c == '{') {
            key = string();
            if (!take(':')) throw bad();
          }
          node.add(key, value(depth + 1));
        } while (take(','));
        if (!take(end)) throw bad();
        return node;
      }
      int start = pos;
      while (pos < s.length() && ",]} \r\n\t".indexOf(s.charAt(pos)) < 0) pos++;
      String word = s.substring(start, pos);
      if (!word.matches("true|false|null|-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?"))
        throw bad();
      return new Json('v', word);
    }
  }
}
