package com.winlator.wowmobile.touch;

/** Remote-editor composition state. Retains only a length, never entered text. */
public final class WrathRTTextInput {
    public interface Sink { void codePoint(int value); void backspace(); void deleteForward(); }
    private final Sink sink;
    private int composingLength;
    public WrathRTTextInput(Sink sink) { this.sink = sink; }
    public void compose(CharSequence text) { replace(text, true); }
    public void commit(CharSequence text) { replace(text, false); }
    private void replace(CharSequence text, boolean composing) {
        for (int i = 0; i < composingLength; i++) sink.backspace();
        composingLength = 0;
        if (text == null) return;
        int count = 0;
        for (int i = 0; i < text.length();) {
            int value = Character.codePointAt(text, i);
            i += Character.charCount(value);
            if (Character.isSurrogate((char)value) && value <= 0xffff) continue;
            sink.codePoint(value);
            count++;
        }
        composingLength = composing ? count : 0;
    }
    public void finishComposition() { composingLength = 0; }
    public void delete(int before, int after) {
        before = Math.max(0, Math.min(4096, before));
        after = Math.max(0, Math.min(4096, after));
        composingLength = Math.max(0, composingLength - before);
        for (int i = 0; i < before; i++) sink.backspace();
        for (int i = 0; i < after; i++) sink.deleteForward();
    }
    public static int xKeysym(int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) throw new IllegalArgumentException("Invalid Unicode code point");
        return codePoint <= 255 ? codePoint : 0x01000000 | codePoint;
    }
}
