package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.winlator.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/** A guided look at the real launcher controls, including the report button in Options. */
final class LauncherTutorial {
    private static final String POSITION = "launcher_tutorial_step";
    private static final int FINISHED = -1;
    // Store the stable step id, since Play and Eco can be hidden for some installations.
    private enum Page {
        LAUNCHER, SOURCES(GameFilesPage.SOURCE), LOCAL(GameFilesPage.DEVICE), ZIP(GameFilesPage.ZIP), ECO, OPTIONS;
        final GameFilesPage files;
        Page() { this(null); }
        Page(GameFilesPage files) { this.files = files; }
    }

    private enum Step {
        WELCOME(15), CLIENT(0), FILES(1), DEVICE(12, Page.SOURCES), FIND(13, Page.LOCAL), COPY(8, Page.LOCAL),
        OFFICIAL_DOWNLOAD(16, Page.SOURCES),
        ZIP_SOURCE(14, Page.SOURCES), LINK(9, Page.ZIP), DOWNLOAD(10, Page.ZIP),
        SWITCH(2), PLAY(3), ECO(4), LIMIT(11, Page.ECO), NOTES(5), OPTIONS(6), REPORT(7, Page.OPTIONS);

        final int id;
        final Page page;
        Step(int id) { this(id, Page.LAUNCHER); }
        Step(int id, Page page) { this.id = id; this.page = page; }
    }

    private final Activity activity;
    private final SharedPreferences preferences;
    private final Supplier<AlertDialog> openOptions;
    private final Function<GameFilesPage, AlertDialog> openFiles;
    private final Supplier<AlertDialog> openEco;
    private final Runnable finished;
    private final List<Step> steps = new ArrayList<>();
    private Dialog guide;
    private AlertDialog details;
    private Page page = Page.LAUNCHER;
    private Spotlight screen;
    private int index;
    private final Runnable afterLayout = this::show;

    LauncherTutorial(Activity activity, SharedPreferences preferences, Supplier<AlertDialog> openOptions,
                     Function<GameFilesPage, AlertDialog> openFiles, Supplier<AlertDialog> openEco, Runnable finished) {
        this.activity = activity;
        this.preferences = preferences;
        this.openOptions = openOptions;
        this.openFiles = openFiles;
        this.openEco = openEco;
        this.finished = finished;
    }

    boolean pending() {
        return preferences.getInt(POSITION, Step.WELCOME.id) != FINISHED;
    }

    void restart() {
        preferences.edit().putInt(POSITION, Step.WELCOME.id).apply();
        show();
    }

    void show() {
        if (!pending() || guide != null || activity.isFinishing() || activity.isDestroyed()) return;
        View root = activity.findViewById(android.R.id.content);
        // During the first onResume even visible controls report isShown() == false.
        root.removeCallbacks(afterLayout);
        if (!root.isLaidOut() || !root.isAttachedToWindow()) {
            root.postOnAnimation(afterLayout);
            return;
        }
        steps.clear();
        for (Step step : Step.values()) {
            if (step == Step.PLAY && !visible(R.id.BTPlay)) continue;
            if ((step == Step.ECO || step == Step.LIMIT) && !visible(R.id.WrathRTEcoMode)) continue;
            if (step.page.files != null && openFiles == null) continue;
            steps.add(step);
        }
        index = 0;
        int saved = preferences.getInt(POSITION, Step.WELCOME.id);
        for (int i = 0; i < steps.size(); i++) if (steps.get(i).id == saved) index = i;
        display();
    }

    private boolean visible(int id) {
        View view = activity.findViewById(id);
        return view != null && view.isShown();
    }

    private View files() {
        return activity.findViewById(visible(R.id.BTGameFiles) ? R.id.BTGameFiles : R.id.BTWrathRTAccount);
    }

    private void display() {
        Step step = steps.get(index);
        if (step.page != page) {
            closeGuide();
            closeDetails();
            page = step.page;
            switch (page) {
                case SOURCES: case LOCAL: case ZIP: details = openFiles.apply(page.files); break;
                case ECO: details = openEco.get(); break;
                case OPTIONS: details = openOptions.get(); break;
                default: break;
            }
        }
        if (guide == null) {
            guide = new Dialog(activity, android.R.style.Theme_Material_NoActionBar_Fullscreen);
            Window window = guide.getWindow();
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            guide.setCanceledOnTouchOutside(false);
            guide.setOnCancelListener(d -> {
                if (index == 0) {
                    dispose();
                    activity.finish();  // Reopening resumes the unfinished guide.
                }
                else {
                    closeGuide();
                    move(-1);
                }
            });
            screen = new Spotlight();
            guide.setContentView(screen);
            guide.show();
            com.winlator.core.AppUtils.hideSystemUI(window);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        View target;
        String heading;
        int body;
        switch (step) {
            case WELCOME:
                target = null;
                heading = activity.getString(R.string.tour_welcome);
                body = R.string.tour_welcome_body;
                break;
            case CLIENT:
                target = activity.findViewById(R.id.ImitoSceneSubtitle);
                heading = activity.getString(R.string.tour_client);
                body = R.string.tour_client_body;
                break;
            case FILES:
                target = files();
                heading = label("Game files");
                body = openFiles == null ? R.string.tour_files_body : R.string.tour_files_public_body;
                break;
            case DEVICE:
                target = details.findViewById(R.id.ImitoFilesDevice);
                heading = activity.getString(R.string.files_on_device);
                body = R.string.tour_device_body;
                break;
            case FIND:
                target = details.findViewById(R.id.ImitoFindClients);
                heading = activity.getString(R.string.files_find_installed);
                body = R.string.tour_find_body;
                break;
            case COPY:
                target = details.findViewById(R.id.ImitoChooseFolder);
                heading = activity.getString(R.string.tour_choose_folder);
                body = R.string.tour_copy_body;
                break;
            case OFFICIAL_DOWNLOAD:
                target = details.findViewById(R.id.ImitoFilesDownload);
                heading = label("Download a client");
                body = R.string.tour_official_download_body;
                break;
            case ZIP_SOURCE:
                target = details.findViewById(R.id.ImitoFilesZip);
                heading = activity.getString(R.string.files_from_link);
                body = R.string.tour_zip_source_body;
                break;
            case LINK:
                target = details.findViewById(R.id.ImitoClientZipLink);
                heading = activity.getString(R.string.tour_zip_title);
                body = R.string.tour_link_body;
                break;
            case DOWNLOAD:
                target = details.getButton(AlertDialog.BUTTON_POSITIVE);
                heading = activity.getString(R.string.tour_download_zip);
                body = R.string.tour_download_body;
                break;
            case SWITCH:
                boolean arrow = visible(R.id.BTClientSelect);
                target = arrow ? activity.findViewById(R.id.BTClientSelect) : files();
                heading = label("Choose client");
                body = arrow ? R.string.tour_switch_body : R.string.tour_switch_empty;
                break;
            case PLAY:
                target = activity.findViewById(R.id.BTPlay);
                heading = label("Play");
                body = R.string.tour_play_body;
                break;
            case ECO:
                target = activity.findViewById(R.id.WrathRTEcoMode);
                heading = label("Eco mode");
                body = R.string.tour_eco_body;
                break;
            case LIMIT:
                target = details.findViewById(R.id.ImitoEcoForty);
                heading = label("Eco FPS limit");
                body = R.string.tour_limit_body;
                break;
            case NOTES:
                target = activity.findViewById(R.id.BTImitoDistribution);
                heading = label("Patch notes");
                body = R.string.tour_notes_body;
                break;
            case OPTIONS:
                target = activity.findViewById(R.id.BTImitoSettings);
                heading = label("Options");
                body = R.string.tour_options_body;
                break;
            case REPORT:
                target = details.findViewById(R.id.BTImitoGameCrashReport);
                heading = label("Report a problem");
                body = R.string.tour_report_body;
                break;
            default: throw new AssertionError(step);
        }
        preferences.edit().putInt(POSITION, step.id).apply();
        if (step.page.files != null) {
            // The user can move in either direction through a scrollable dialog.
            target.post(() -> {
                if (target.isAttachedToWindow())
                    target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), target.getHeight()), true);
            });
        }
        String copy = step == Step.WELCOME
                ? activity.getString(body, label("Options"), label("Report a problem"))
                : activity.getString(body);
        screen.present(target, heading, copy);
    }

    private void move(int delta) {
        index += delta;
        if (index == steps.size()) finish();
        else display();
    }

    private void finish() {
        preferences.edit().putInt(POSITION, FINISHED).apply();
        dispose();
        if (!activity.isFinishing() && !activity.isDestroyed()) finished.run();
    }

    void dispose() {
        View root = activity.findViewById(android.R.id.content);
        root.removeCallbacks(afterLayout);
        closeGuide();
        closeDetails();
    }

    private void closeGuide() {
        if (guide != null) {
            guide.setOnCancelListener(null);
            guide.dismiss();
            guide = null;
            screen = null;
        }
    }

    private void closeDetails() {
        if (details != null) {
            details.dismiss();
            details = null;
        }
        page = Page.LAUNCHER;
    }

    private String label(String key) { return ImitoLanguage.label(activity, key); }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private final class Spotlight extends FrameLayout {
        private final RectF hole = new RectF();
        private final RectF previousHole = new RectF();
        private final Rect visible = new Rect();
        private final int[] origin = new int[2];
        private final int[] location = new int[2];
        private final Path mask = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScrollView panel;
        private final TextView counter, title, description;
        private final Button back, next;
        private View anchor;

        Spotlight() {
            super(activity);
            setWillNotDraw(false);
            panel = new ScrollView(activity);
            panel.setFillViewport(false);
            GradientDrawable background = new GradientDrawable();
            background.setColor(0xff172027);
            background.setCornerRadius(dp(10));
            background.setStroke(dp(1), 0xffad915b);
            panel.setBackground(background);
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            Locale locale = Locale.forLanguageTag(ImitoLanguage.selected(activity));
            content.setLayoutDirection(android.text.TextUtils.getLayoutDirectionFromLocale(locale));
            content.setPadding(dp(14), dp(10), dp(14), dp(6));
            content.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            panel.addView(content);
            addView(panel);
            LinearLayout header = new LinearLayout(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            title = text(18, 0xffebd39d);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setAccessibilityHeading(true);
            header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            counter = text(13, 0xffcad1d2);
            counter.setPaddingRelative(dp(8), 0, 0, 0);
            header.addView(counter);
            content.addView(header);
            description = text(15, 0xfff4f2ec);
            description.setPadding(0, dp(5), 0, dp(5));
            content.addView(description);
            LinearLayout actions = new LinearLayout(activity);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            content.addView(actions);
            actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            back = button(actions, label("Back"), v -> move(-1));
            actions.addView(new android.widget.Space(activity), new LinearLayout.LayoutParams(0, 1, 1));
            next = button(actions, label("Next"), v -> move(1));
            getViewTreeObserver().addOnPreDrawListener(() -> { locate(); return true; });
        }

        private TextView text(int size, int color) {
            TextView view = new TextView(activity);
            ImitoLanguage.font(view);
            view.setTextSize(size);
            view.setTextColor(color);
            view.setGravity(Gravity.START);
            return view;
        }

        private Button button(LinearLayout row, String caption, OnClickListener click) {
            Button b = new Button(activity, null, android.R.attr.borderlessButtonStyle);
            ImitoLanguage.font(b);
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(dp(48));
            b.setPadding(dp(2), 0, dp(2), 0);
            b.setTextSize(14);
            b.setTextColor(0xffebd39d);
            b.setText(caption);
            b.setOnClickListener(click);
            row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
            return b;
        }

        void present(View target, String heading, String copy) {
            anchor = target;
            title.setText(heading);
            description.setText(copy);
            counter.setText(String.format(Locale.forLanguageTag(ImitoLanguage.selected(activity)),
                    "%d / %d", index + 1, steps.size()));
            back.setVisibility(index == 0 ? INVISIBLE : VISIBLE);
            next.setText(label(index == steps.size() - 1 ? "Done" : "Next"));
            panel.scrollTo(0, 0);
            setAccessibilityPaneTitle(heading);
            announceForAccessibility(heading + ". " + copy);
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(w, h);
            int width = Math.min(dp(350), w - dp(20));
            if (w > h) width = Math.min(width, Math.max(dp(224), (w - dp(36)) / 2));
            panel.measure(MeasureSpec.makeMeasureSpec(Math.max(1, width), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(1, h - dp(20)), MeasureSpec.AT_MOST));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            locate();
        }

        private void trimToArtwork() {
            if (anchor.getId() == R.id.BTImitoSettings) {
                visible.intersect(anchor.getPaddingLeft(), anchor.getPaddingTop(),
                        anchor.getWidth() - anchor.getPaddingRight(), anchor.getHeight() - anchor.getPaddingBottom());
                return;
            }
            // These labels deliberately have larger touch targets than their visible ink.
            if (anchor.getId() != R.id.BTImitoDistribution && anchor.getId() != R.id.ImitoSceneSubtitle &&
                    anchor.getId() != R.id.BTClientSelect) return;
            TextView label = (TextView) anchor;
            Layout layout = label.getLayout();
            if (layout == null || layout.getLineCount() == 0) return;
            float left = layout.getWidth(), right = 0;
            for (int i = 0; i < layout.getLineCount(); i++) {
                left = Math.min(left, layout.getLineLeft(i));
                right = Math.max(right, layout.getLineRight(i));
            }
            int x = label.getCompoundPaddingLeft() - label.getScrollX();
            int y = label.getTotalPaddingTop() - label.getScrollY();
            visible.intersect(x + (int) Math.floor(left), y, x + (int) Math.ceil(right), y + layout.getHeight());
        }

        private void locate() {
            if (getWidth() == 0 || getHeight() == 0) return;
            previousHole.set(hole);
            hole.setEmpty();
            if (anchor != null && anchor.getLocalVisibleRect(visible)) {
                trimToArtwork();
                anchor.getLocationOnScreen(location);
                getLocationOnScreen(origin);
                visible.offset(location[0] - origin[0], location[1] - origin[1]);
                hole.set(visible);
                hole.inset(-dp(3), -dp(3));
                // Keep the entire outline inside the drawing surface even for an edge-aligned button.
                int edge = dp(2);
                if (!hole.intersect(edge, edge, getWidth() - edge, getHeight() - edge)) hole.setEmpty();
            }
            // Use the side with the most room and keep the card inside the visible window.
            int margin = dp(10), pw = panel.getMeasuredWidth(), ph = panel.getMeasuredHeight();
            float x = clamp(hole.centerX() - pw / 2f, margin, getWidth() - margin - pw);
            float y = clamp(hole.centerY() - ph / 2f, margin, getHeight() - margin - ph);
            float below = getHeight() - hole.bottom - ph - 2 * margin;
            float above = hole.top - ph - 2 * margin;
            float right = getWidth() - hole.right - pw - 2 * margin;
            float left = hole.left - pw - 2 * margin;
            float best = Math.max(Math.max(below, above), Math.max(right, left));
            if (best == below) y = hole.bottom + margin;
            else if (best == above) y = hole.top - ph - margin;
            else if (best == right) x = hole.right + margin;
            else x = hole.left - pw - margin;
            if (anchor == null) {
                x = (getWidth() - pw) / 2f;
                y = (getHeight() - ph) / 2f;
            }
            WindowInsets insets = getRootWindowInsets();
            android.graphics.Insets cutout = insets == null ? android.graphics.Insets.NONE :
                    insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
            panel.setTranslationX(clamp(x, margin + cutout.left, getWidth() - cutout.right - margin - pw));
            panel.setTranslationY(clamp(y, margin + cutout.top, getHeight() - cutout.bottom - margin - ph));
            if (!hole.equals(previousHole)) invalidate();
        }

        private float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(value, max));
        }

        @Override protected void onDraw(Canvas canvas) {
            mask.reset();
            mask.setFillType(Path.FillType.EVEN_ODD);
            mask.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            mask.addRoundRect(hole, dp(8), dp(8), Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xb5000000);
            canvas.drawPath(mask, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(0xffe0bf79);
            canvas.drawRoundRect(hole, dp(8), dp(8), paint);
        }
    }
}
