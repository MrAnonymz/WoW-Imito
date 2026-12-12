package com.winlator.wowmobile.touch;

import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;

/** No mirrored EditText, surrounding text, clipboard access or credential storage. */
final class WrathRTInputConnection extends BaseInputConnection {
    private final WrathRTTouchView view;
    private final WrathRTTextInput text;
    WrathRTInputConnection(WrathRTTouchView view) {
        super(view, false);
        this.view = view;
        text = new WrathRTTextInput(view.getTextInputSink());
    }
    @Override public boolean commitText(CharSequence value, int cursor) { text.commit(value); return true; }
    @Override public boolean setComposingText(CharSequence value, int cursor) { text.compose(value); return true; }
    @Override public boolean finishComposingText() { text.finishComposition(); return true; }
    @Override public boolean deleteSurroundingText(int before, int after) { text.delete(before, after); return true; }
    @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) { return deleteSurroundingText(before, after); }
    @Override public CharSequence getTextBeforeCursor(int length, int flags) { return ""; }
    @Override public CharSequence getTextAfterCursor(int length, int flags) { return ""; }
    @Override public CharSequence getSelectedText(int flags) { return ""; }
    @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) { return null; }
    @Override public boolean performContextMenuAction(int id) { return false; }
    @Override public boolean performEditorAction(int action) {
        text.finishComposition();
        if (action == EditorInfo.IME_ACTION_NEXT) view.sendImeKey(KeyEvent.KEYCODE_TAB);
        else if (action == EditorInfo.IME_ACTION_PREVIOUS) return false;
        else view.sendImeKey(KeyEvent.KEYCODE_ENTER);
        view.onImeAction(action);
        return true;
    }
    @Override public boolean sendKeyEvent(KeyEvent event) {
        boolean handled = view.sendImeKeyEvent(event);
        // Some IMEs send an Enter key pair instead of performEditorAction(DONE),
        // including numeric token keyboards. Submit once, then finish the editor.
        if ((event.getKeyCode() == KeyEvent.KEYCODE_ENTER || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER)
                && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled())
            view.onImeEnterKey();
        return handled;
    }
    @Override public void closeConnection() { text.finishComposition(); super.closeConnection(); }
}
