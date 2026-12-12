package com.winlator.wowmobile;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native, offline blocks for the installed notes; content is never rewritten. */
final class ReleaseNotesView extends ScrollView {
    private static final int GOLD = 0xffe7c77e;
    private static final int BODY = 0xffd7dce3;

    ReleaseNotesView(Context context, String markdown, String dialogTitle) {
        super(context);
        setPadding(dp(20), dp(4), dp(20), dp(12));
        setClipToPadding(false);
        LinearLayout column = vertical();
        addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout section = column;
        int sectionCount = 0;
        boolean firstContent = true;
        String[] lines = markdown.split("\\r?\\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty()) continue;
            if (firstContent && line.equals("# " + dialogTitle)) {
                firstContent = false;
                continue; // Already presented by the fixed dialog title.
            }
            firstContent = false;
            String[] columns = tableCells(line);
            if (columns != null && index + 1 < lines.length && tableSeparator(lines[index + 1], columns.length)) {
                int columnCount = columns.length;
                LinearLayout table = vertical();
                table.addView(tableRow(columns, true), block(0, 0));
                index++; // GFM delimiter controls structure; it is not visible content.
                while (index + 1 < lines.length && (columns = tableCells(lines[index + 1])) != null &&
                        columns.length == columnCount) {
                    View divider = new View(context);
                    divider.setBackgroundColor(0xff3a4855);
                    table.addView(divider, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
                    table.addView(tableRow(columns, false), block(0, 0));
                    index++;
                }
                section.addView(table, block(4, 16));
                continue;
            }
            if (line.startsWith("## ") || line.startsWith("# ")) {
                section = column;
                boolean firstSection = sectionCount++ == 0;
                if (firstSection) {
                    section = vertical();
                    section.setPadding(dp(14), dp(14), dp(14), dp(2));
                    GradientDrawable card = new GradientDrawable();
                    card.setColor(0xff202b36);
                    card.setCornerRadius(dp(8));
                    card.setStroke(dp(1), 0xff3a4855);
                    section.setBackground(card);
                    column.addView(section, block(0, 0));
                }
                TextView heading = text(line.substring(line.startsWith("## ") ? 3 : 2));
                heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                heading.setTextSize(20);
                heading.setTextColor(GOLD);
                heading.setAccessibilityHeading(true);
                section.addView(heading, block(firstSection ? 0 : 24, 14));
            } else if (line.startsWith("- ")) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                TextView bullet = text("\u2022");
                bullet.setTextColor(GOLD);
                bullet.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(bullet, new LinearLayout.LayoutParams(dp(18), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView content = text(line.substring(2));
                content.setTextIsSelectable(true);
                row.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                section.addView(row, block(0, 14));
            } else {
                TextView paragraph = text(line);
                paragraph.setTextIsSelectable(true);
                section.addView(paragraph, block(4, 16));
            }
        }
    }

    /** Strict three/four-column tables; other pipe text remains a paragraph. */
    static String[] tableCells(String raw) {
        String line = raw.trim();
        if (line.startsWith("|")) line = line.substring(1);
        if (line.endsWith("|") && !escapedPipe(line, line.length() - 1))
            line = line.substring(0, line.length() - 1);
        java.util.ArrayList<String> cells = new java.util.ArrayList<>();
        StringBuilder cell = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char value = line.charAt(i);
            if (value == '|') {
                if (escapedPipe(line, i)) {
                    cell.setLength(cell.length() - 1); // Markdown's escaped literal pipe.
                    cell.append('|');
                } else {
                    cells.add(cell.toString().trim());
                    if (cells.size() > 3) return null;
                    cell.setLength(0);
                }
            } else cell.append(value);
        }
        cells.add(cell.toString().trim());
        return cells.size() == 3 || cells.size() == 4 ? cells.toArray(new String[0]) : null;
    }

    private static boolean escapedPipe(String line, int at) {
        int slashes = 0;
        while (at > 0 && line.charAt(--at) == '\\') slashes++;
        return (slashes & 1) != 0;
    }

    static boolean tableSeparator(String line) {
        String[] cells = tableCells(line);
        if (cells == null) return false;
        for (String cell : cells) if (!cell.matches(":?-{3,}:?")) return false;
        return true;
    }

    static boolean tableSeparator(String line, int columns) {
        String[] cells = tableCells(line);
        return cells != null && cells.length == columns && tableSeparator(line);
    }

    private LinearLayout tableRow(String[] columns, boolean header) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (header) row.setBackgroundColor(0xff202b36);
        for (int i = 0; i < columns.length; i++) {
            TextView cell = text(columns[i]); // Uses the same escaped inline spans as every paragraph.
            cell.setTextSize(15);
            cell.setPadding(dp(6), dp(10), dp(6), dp(10));
            cell.setGravity(i == 0 ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
            cell.setTextIsSelectable(true);
            if (header) {
                cell.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                cell.setTextColor(GOLD);
                cell.setAccessibilityHeading(true);
            }
            // Zero width plus weights keeps long client names/font scaling wrapped
            // inside the dialog, with equally sized, centered numeric columns.
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,
                    i == (columns.length == 4 ? 1 : 0) ? 1.6f : 1f));
        }
        return row;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String source) {
        TextView view = new TextView(getContext());
        view.setTypeface(Typeface.SANS_SERIF);
        view.setTextSize(16);
        view.setTextColor(BODY);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(0, 1.15f);
        SpannableStringBuilder styled = new SpannableStringBuilder(Html.fromHtml(
                ReleaseNotesFormatter.inline(source), Html.FROM_HTML_MODE_COMPACT));
        for (StyleSpan span : styled.getSpans(0, styled.length(), StyleSpan.class)) {
            if ((span.getStyle() & Typeface.BOLD) != 0) styled.setSpan(
                    new ForegroundColorSpan(GOLD), styled.getSpanStart(span), styled.getSpanEnd(span),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setText(styled);
        return view;
    }

    private LinearLayout.LayoutParams block(int before, int after) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(before);
        params.bottomMargin = dp(after);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // Reserve space for the native title and fixed Close button in landscape.
        int available = Math.round(getResources().getDisplayMetrics().heightPixels * 0.62f);
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
            available = Math.min(available, MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST));
    }
}
