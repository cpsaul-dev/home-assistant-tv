package org.homeruntime.tv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import android.widget.TextView;

final class NordicPanel {
    private static final String SETUP_LAYERS = "home-setup-layers";
    static final int PAPER = HomeVisual.PAPER;
    static final int INK = HomeVisual.INK;
    static final int INK_BLUE = HomeVisual.NAVY;
    private final Activity activity;
    final LinearLayout content;
    final TextView heading;
    private boolean settingsLayout;

    NordicPanel settingsLayout() {
        settingsLayout = true;
        heading.setTextSize(HomeVisual.TITLE_SP);
        return this;
    }
    private final boolean centered;
    private final boolean quickHome;
    private final java.util.List<Button> backButtons = new java.util.ArrayList<>();
    private boolean darkBackSurface;
    private LinearLayout homeActions;
    private View roomRail;
    private View addGuideAnchor, settingsGuideAnchor;
    private TextView connectionIndicator;
    private ScrollView dashboardScroll;
    private LoadingIndicator dashboardRefresh;

    boolean dashboardAtTop() {
        return dashboardScroll != null && !dashboardScroll.canScrollVertically(-1);
    }

    void showDashboardRefresh(boolean showing) {
        if (dashboardRefresh == null && showing && dashboardScroll != null
                && dashboardScroll.getParent() instanceof FrameLayout layers) {
            var theme = new ContextThemeWrapper(activity,
                    com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
            var progress = new LoadingIndicator(theme);
            progress.setIndicatorColor(INK_BLUE);
            progress.setContainerColor(PAPER);
            progress.setContentDescription(activity.getText(R.string.checking));
            var position = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            position.topMargin = dashboardScroll.getPaddingTop() + dp(8);
            layers.addView(progress, position);
            dashboardRefresh = progress;
        }
        if (dashboardRefresh == null) return;
        if (showing) dashboardRefresh.show();
        else dashboardRefresh.hide();
    }
    private ScrollView compactDialogScroll;
    private View roomDrawer;
    private CategoryScroller categories;
    private View roomDismissArea;
    private ValueAnimator roomAnimation;
    private float roomProgress;
    private int roomSurfaceWidth;
    private int roomActionsOffset;
    private int roomDrawerWidth;
    private int roomFadeWidth;
    private int roomDirection;
    private int roomEdge;

    NordicPanel(Activity activity, int title) {
        this(activity, title, false);
    }

    NordicPanel(Activity activity, int title, boolean centered) {
        this(activity, title, centered, false);
    }

    NordicPanel(Activity activity, int title, boolean centered, boolean quickHome) {
        this.activity = activity;
        this.centered = centered;
        this.quickHome = quickHome;
        darkBackSurface = quickHome;
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(activity.getResources().getConfiguration().screenWidthDp >= 720 ? 48 : 24);
        content.setPadding(inset, dp(32), inset, dp(32));
        heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(centered ? 27 : isTelevision() ? 32 : 29);
        heading.setTypeface(HomeVisual.DISPLAY);
        heading.setTextColor(quickHome ? Color.WHITE : INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        if (centered) {
            heading.setGravity(Gravity.CENTER);
            // Leave the same breathing room under every sheet title, whatever comes first below it.
            heading.setPadding(0, 0, 0, dp(6));
        }
        content.addView(heading);
    }

    void welcomeSpacing() {
        content.addView(new View(activity), new LinearLayout.LayoutParams(1, dp(16)));
    }

    void foregroundText(TextView view) {
        view.setTextColor(centered && !quickHome ? INK : Color.WHITE);
        view.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
    }

    Button category(LinearLayout row, int label, View.OnClickListener listener) {
        Button button = control(label, listener);
        button.setTextSize(14);
        button.setMinWidth(dp(96));
        button.setMinimumWidth(dp(96));
        button.setMinHeight(dp(HomeVisual.COMPACT_PILL_HEIGHT));
        button.setMinimumHeight(0);
        button.setPadding(dp(12), dp(3), dp(12), dp(3));
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        var placement = new LinearLayout.LayoutParams(-2, -1);
        if (row.getChildCount() != 0) placement.setMarginStart(dp(6));
        row.addView(button, placement);
        return button;
    }

    HorizontalScrollView categoryStrip(LinearLayout row) {
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int size = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int width = dp(96);
        int height = dp(HomeVisual.COMPACT_PILL_HEIGHT);
        for (int i = 0; i < row.getChildCount(); i++) {
            var button = (Button) row.getChildAt(i);
            button.measure(size, size);
            width = Math.max(width, button.getMeasuredWidth());
            height = Math.max(height, button.getMeasuredHeight());
        }
        int screenWidth = activity.getResources().getConfiguration().screenWidthDp;
        width = Math.min(width + dp(4), dp(Math.max(96, screenWidth - 48)));
        for (int i = 0; i < row.getChildCount(); i++) {
            var button = row.getChildAt(i);
            var position = button.getLayoutParams();
            position.width = width;
            position.height = height;
        }
        categories = new CategoryScroller(activity, row, width, dp(6), isTelevision());
        return configureStrip(categories, row);
    }

    private static class PillStrip extends HorizontalScrollView {
        final LinearLayout row;

        PillStrip(Activity activity, LinearLayout row, boolean television) {
            super(activity);
            this.row = row;
            setClipToPadding(television);
            row.setClipToPadding(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            // On touch screens a strip wider than the panel fades out instead of ending in a hard cut.
            setHorizontalFadingEdgeEnabled(!television);
            setFadingEdgeLength(Math.round(28 * activity.getResources().getDisplayMetrics().density));
        }

        final int contentViewportWidth() {
            return getWidth() - getPaddingLeft() - getPaddingRight();
        }
    }

    private static final class CategoryScroller extends PillStrip {
        private final int desiredWidth;
        private final int gap;
        private final boolean television;
        private boolean besideDrawer;

        void besideDrawer(boolean visible) {
            if (television || besideDrawer == visible) return;
            besideDrawer = visible;
            invalidate();
        }

        @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
            // The screen edge becomes an interior seam when Rooms pushes the dashboard.
            // Only clip the pill that crosses that seam. Keep scroll, focus and selection.
            int saved = canvas.save();
            if (besideDrawer) {
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                int edge = getScrollX() + (rtl ? getWidth() : 0);
                for (int i = 0; i < row.getChildCount(); i++) {
                    View pill = row.getChildAt(i);
                    if (pill.getVisibility() != VISIBLE) continue;
                    int left = row.getLeft() + pill.getLeft();
                    int right = row.getLeft() + pill.getRight();
                    if (left < edge && right > edge) {
                        canvas.clipRect(rtl ? getScrollX() : right, 0,
                                rtl ? left : getScrollX() + getWidth(), getHeight());
                        break;
                    }
                }
            }
            super.dispatchDraw(canvas);
            canvas.restoreToCount(saved);
        }

        private boolean dragging;
        private boolean towardEnd;
        private final Runnable finishAtLastCategory = () -> {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                View last = row.getChildAt(i);
                if (last.getVisibility() != VISIBLE) continue;
                int left = row.getLeft() + last.getLeft() - getScrollX();
                int right = row.getLeft() + last.getRight() - getScrollX();
                if (rtl && left < 0 && right > 0) settleAt(0);
                if (!rtl && left < getWidth() && right > getWidth()) {
                    settleAt(row.getRight() - getWidth());
                }
                return;
            }
        };

        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> {
                    dragging = true;
                    towardEnd = false;
                    removeCallbacks(finishAtLastCategory);
                }
                case android.view.MotionEvent.ACTION_UP -> {
                    dragging = false;
                    scheduleLastCategory();
                }
                case android.view.MotionEvent.ACTION_CANCEL -> {
                    dragging = false;
                    towardEnd = false;
                    removeCallbacks(finishAtLastCategory);
                }
            }
            return super.dispatchTouchEvent(event);
        }

        @Override protected void onScrollChanged(int x, int y, int previousX, int previousY) {
            super.onScrollChanged(x, y, previousX, previousY);
            if (television || x == previousX || !isAttachedToWindow()) return;
            towardEnd = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? x < previousX : x > previousX;
            scheduleLastCategory();
        }

        private void settleAt(int x) {
            if (ValueAnimator.areAnimatorsEnabled()) smoothScrollTo(x, 0);
            else scrollTo(x, 0);
        }

        private void scheduleLastCategory() {
            removeCallbacks(finishAtLastCategory);
            if (!television && !dragging && towardEnd) postDelayed(finishAtLastCategory, 90);
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(finishAtLastCategory);
            super.onDetachedFromWindow();
        }

        private void revealFocusedCategory() {
            View focus = row.getFocusedChild();
            if (focus == null) return;
            int viewport = contentViewportWidth();
            int left = getScrollX();
            int right = left + viewport;
            if (focus.getLeft() < left) scrollTo(focus.getLeft(), 0);
            else if (focus.getRight() > right) scrollTo(focus.getRight() - viewport, 0);
        }

        CategoryScroller(Activity activity, LinearLayout row, int width, int gap, boolean television) {
            super(activity, row, television);
            desiredWidth = width;
            this.gap = gap;
            this.television = television;
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = View.MeasureSpec.getSize(widthSpec) - row.getPaddingLeft() - row.getPaddingRight()
                    - getPaddingLeft() - getPaddingRight();
            if (width > gap) {
                int count = Math.max(1, (width + gap) / (desiredWidth + gap));
                int slot = Math.max(1, (width + gap) / count);
                boolean first = true;
                for (int i = 0; i < row.getChildCount(); i++) {
                    View child = row.getChildAt(i);
                    var placement = (LinearLayout.LayoutParams) child.getLayoutParams();
                    placement.width = slot - gap;
                    placement.setMarginStart(first ? 0 : gap);
                    if (child.getVisibility() != View.GONE) first = false;
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }

        @Override public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            if (television && isLaidOut()) revealFocusedCategory();
        }
    }

    void categoryRow(LinearLayout parent, String label, View.OnClickListener listener) {
        Button button = control(0, listener);
        button.setText(label);
        add(parent, button);
    }

    static void hideWhenEmpty(TextView status) {
        status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
        status.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable text) {
                status.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
            }
        });
    }

    TextView compactStatus(int image) {
        var label = status();
        var params = (LinearLayout.LayoutParams) label.getLayoutParams();
        params.width = LinearLayout.LayoutParams.WRAP_CONTENT;
        params.gravity = Gravity.CENTER_HORIZONTAL;
        label.setLayoutParams(params);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setPadding(0,0,0,0);
        label.setCompoundDrawablesRelative(actionIcon(image,24),null,null,null);
        label.setCompoundDrawablePadding(dp(HomeVisual.CONTROL_GAP));
        return label;
    }

    TextView status() {
        TextView view = new TextView(activity);
        view.setTextColor(quickHome ? Color.WHITE : INK);
        view.setTextSize(settingsLayout ? HomeVisual.SETTINGS_SP : 17);
        if (centered) view.setGravity(Gravity.CENTER);
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        view.setPadding(0, dp(6), 0, dp(6));
        add(content, view);
        return view;
    }

    LinearProgressIndicator progress() {
        var themed = new ContextThemeWrapper(activity,
                com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        var bar = (LinearProgressIndicator) LayoutInflater.from(themed)
                .inflate(R.layout.setup_progress, content, false);
        bar.setIndicatorColor(INK_BLUE);
        bar.setTrackColor(0xffddd0c2);
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(-1, -2);
        placement.setMarginStart(dp(12));
        placement.setMarginEnd(dp(12));
        placement.topMargin = dp(16);
        placement.bottomMargin = dp(12);
        content.addView(bar, placement);
        return bar;
    }

    TextView section(int label) {
        TextView view = new TextView(activity);
        if (label != 0) view.setText(label);
        view.setTextColor(quickHome ? Color.WHITE : INK);
        view.setTextSize(19);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, dp(16), 0, 0);
        add(content, view);
        return view;
    }

    void description(int label, int detail) {
        TextView heading = new TextView(activity);
        heading.setText(label);
        heading.setTextSize(16);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        add(content, heading);

        TextView text = new TextView(activity);
        text.setText(detail);
        text.setTextColor(INK);
        text.setTextSize(15);
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(2);
        content.addView(text, placement);
    }

    Button setting(int label, View.OnClickListener listener) {
        return settingsLayout ? action(label, listener) : compactSetting(action(label, listener));
    }

    Button compactSetting(Button button) {
        button.setMinimumHeight(0);
        button.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        button.setTextSize(HomeVisual.SETTINGS_SP);
        button.setPaddingRelative(dp(HomeVisual.PAGE_INSET),dp(4),dp(HomeVisual.PAGE_INSET),dp(4));
        return button;
    }

    Button action(int label, View.OnClickListener listener) {
        Button button = control(label, listener);
        add(content, button);
        return button;
    }

    /** A secondary text link: no fill at rest, a soft pill only while focused. */
    Button quietAction(int label, View.OnClickListener listener) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(40));
        button.setMinimumHeight(dp(40));
        button.setPadding(dp(16), dp(6), dp(16), dp(6));
        int[][] states = {{android.R.attr.state_focused}, {}};
        var background = new StateListDrawable();
        background.addState(states[0], shape(quickHome ? 0x33ffffff : 0x1a23395b));
        background.addState(states[1], new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        button.setBackground(background);
        button.setTextColor(new ColorStateList(states, quickHome ? new int[]{Color.WHITE, 0xffa4a4ab}
                : new int[]{INK, 0xff625a56}));
        button.setOnClickListener(listener);
        var placement = new LinearLayout.LayoutParams(-2, -2);
        placement.gravity = Gravity.START;
        placement.topMargin = dp(8);
        content.addView(button, placement);
        return button;
    }

    Button primaryAction(int label, View.OnClickListener listener) {
        return coloredAction(label, listener, INK_BLUE, 0xff46658b);
    }

    Button navigationAction(int label, View.OnClickListener listener) {
        return coloredAction(label, listener, 0xff4b5663, 0xff627180);
    }

    private Button coloredAction(int label, View.OnClickListener listener, int fill, int focusedFill) {
        Button button = action(label, listener);
        if (label == R.string.setup_guide_back) return button;
        paint(button, fill, focusedFill);
        return button;
    }

    /** Gives an existing button the look of the sheet's main action (same as a light's on/off). */
    void stylePrimary(Button button) {
        paint(button, INK_BLUE, 0xff46658b);
    }

    private void paint(Button button, int fill, int focusedFill) {
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}};
        int[] fills = {0xffe6ded5, focusedFill, fill};
        var background = new StateListDrawable();
        for (int i = 0; i < states.length; i++) background.addState(states[i], shape(fills[i]));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), background, null));
        button.setTextColor(new ColorStateList(states, new int[]{0xff625a56, Color.WHITE, Color.WHITE}));
    }

    void homeActions(View.OnClickListener rooms, View.OnClickListener add, View.OnClickListener settings) {
        homeActions = new LinearLayout(activity);
        homeActions.setGravity(Gravity.CENTER_VERTICAL);
        boolean television = isTelevision();
        boolean tablet = activity.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        boolean phone = !television && !tablet;
        if (!television && tablet) {
            roomRail = cornerAction(R.string.home_rooms, R.drawable.ic_home_rooms, rooms);
        }
        if (connectionIndicator != null) {
            var status = new LinearLayout.LayoutParams(-2, dp(50));
            status.setMarginStart(0);
            status.setMarginEnd(dp(10));
            homeActions.addView(connectionIndicator, status);
        }
        addGuideAnchor = addCornerAction(R.string.home_add_device, R.drawable.ic_home_add, add, 0);
        settingsGuideAnchor = addCornerAction(R.string.home_more_options, R.drawable.ic_home_more, settings, dp(8));
    }

    TextView homeConnectionLabel() {
        var header = new LinearLayout(activity);
        int width = activity.getResources().getConfiguration().screenWidthDp;
        boolean phone = !isTelevision() && activity.getResources().getConfiguration().smallestScreenWidthDp < 600;
        content.removeView(heading);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        if (width < 1100) header.setPaddingRelative(0, 0, dp(phone ? 130 : 240), 0);
        content.addView(header, 0);
        var label = new TextView(activity);
        if (!phone) label.setText(R.string.home_assistant_name);
        label.setContentDescription(activity.getString(R.string.home_assistant_connected));
        label.setTextSize(13);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setSingleLine(true);
        var dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xff70de95);
        dot.setBounds(0, 0, dp(8), dp(8));
        label.setCompoundDrawablesRelative(null, null, dot, null);
        label.setCompoundDrawablePadding(dp(6));
        foregroundText(label);
        label.setVisibility(View.GONE);
        connectionIndicator = label;
        return label;
    }

    void roomIcon(Button button, int image) {
        button.setCompoundDrawablesRelative(actionIcon(image, 20), null, null, null);
        button.setCompoundDrawablePadding(dp(8));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    }

    View roomDestination(String label, String accessibleLabel, int image, boolean active,
                         View.OnClickListener listener) {
        var button = control(0, listener);
        button.setText(label);
        button.setTextSize(15);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setSelected(active);
        button.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
        button.setContentDescription(accessibleLabel);
        button.setTooltipText(accessibleLabel);
        button.setMinimumHeight(0);
        button.setMinHeight(dp(isTelevision() ? 48 : 40));
        button.setPaddingRelative(dp(12), dp(4), dp(12), dp(4));
        roomIcon(button, image);
        int fill = active ? 0xff18283f : 0xfffff8ee;
        int textColor = active ? Color.WHITE : INK;
        var focused = shape(fill, dp(9999));
        focused.setStroke(dp(2), active ? 0xff819dc2 : INK_BLUE);
        var background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, focused);
        background.addState(new int[0], shape(fill, dp(9999)));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40819dc2), background, null));
        button.setTextColor(textColor);
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(button, ColorStateList.valueOf(textColor));
        var position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = dp(5);
        content.addView(button, position);
        return button;
    }

    View roomControl(LinearLayout row, int label, int image, View.OnClickListener listener) {
        var control = cornerAction(label, image, listener);
        control.setElevation(0f);
        var position = new LinearLayout.LayoutParams(dp(42), dp(42));
        if (row.getChildCount() > 0) position.setMarginStart(dp(6));
        row.addView(control, position);
        return control;
    }

    View roomIconChoice(LinearLayout row, int label, int image, View.OnClickListener listener) {
        var choice = cornerAction(label, image, listener);
        choice.setElevation(0f);
        var selected = shape(Color.WHITE);
        selected.setStroke(dp(2), 0xff47668e);
        var background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, shape(INK_BLUE));
        background.addState(new int[]{android.R.attr.state_selected}, selected);
        background.addState(new int[0], shape(0xfffaf7f1));
        choice.setBackground(background);
        var layout = new LinearLayout.LayoutParams(0, dp(48), 1f);
        if (row.getChildCount() > 0) layout.setMarginStart(dp(8));
        row.addView(choice, layout);
        return choice;
    }

    void prepareRoomDrawer(int widthDp, int fadeWidthDp, boolean phone) {
        if (dashboardScroll == null || !(dashboardScroll.getParent() instanceof FrameLayout layers)) return;
        // The phone gesture always starts at the physical left edge.
        @android.annotation.SuppressLint("RtlHardcoded")
        int edge = phone ? Gravity.LEFT : Gravity.START;
        roomEdge = edge;
        boolean fromLeft = phone
                || activity.getResources().getConfiguration().getLayoutDirection() != View.LAYOUT_DIRECTION_RTL;
        roomDirection = fromLeft ? 1 : -1;
        roomDrawerWidth = dp(widthDp);
        roomFadeWidth = dp(fadeWidthDp);
        roomSurfaceWidth = roomDrawerWidth + roomFadeWidth;
    }

    void openRoomDrawer(View drawer, Runnable dismissOnOutsideTap) {
        if (roomDrawerWidth == 0 || !(dashboardScroll.getParent() instanceof FrameLayout layers)) return;
        stopRoomAnimation();
        removeRoomLayers(layers);
        roomActionsOffset = isTelevision() && homeActions != null
                ? Math.max(0, homeActions.getWidth() + dp(56) - roomSurfaceWidth) : 0;
        var surface = new FrameLayout(activity);
        var shade = createRoomShade(roomDirection > 0);
        surface.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        surface.addView(drawer, new FrameLayout.LayoutParams(roomDrawerWidth, -1, Gravity.TOP | roomEdge));
        roomDrawer = surface;
        if (!isTelevision()) {
            roomDismissArea = new View(activity);
            roomDismissArea.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            roomDismissArea.setOnClickListener(view -> dismissOnOutsideTap.run());
            layers.addView(roomDismissArea, new FrameLayout.LayoutParams(-1, -1));
        }
        // The list and gradient leave the window as one view.
        layers.addView(surface, new FrameLayout.LayoutParams(roomSurfaceWidth, -1, Gravity.TOP | roomEdge));
        dashboardScroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (roomRail != null) roomRail.setVisibility(View.INVISIBLE);
        applyRoomProgress(roomProgress);
        animateRoomTo(1f, null);
    }

    void closeRoomDrawer(Runnable closed) {
        if (dashboardScroll == null || !(dashboardScroll.getParent() instanceof FrameLayout layers)
                || roomDrawer == null) {
            closed.run();
            return;
        }
        animateRoomTo(0f, () -> {
            removeRoomLayers(layers);
            dashboardScroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
            if (roomRail != null) roomRail.setVisibility(View.VISIBLE);
            closed.run();
        });
    }

    private void stopRoomAnimation() {
        var running = roomAnimation;
        roomAnimation = null;
        if (running != null) running.cancel();
    }

    private void animateRoomTo(float end, Runnable finished) {
        stopRoomAnimation();
        if (roomProgress == end || !ValueAnimator.areAnimatorsEnabled()) {
            applyRoomProgress(end);
            if (finished != null) finished.run();
            return;
        }
        var animation = ValueAnimator.ofFloat(roomProgress, end);
        roomAnimation = animation;
        animation.setDuration(Math.round(180 * Math.abs(end - roomProgress)));
        animation.addUpdateListener(value -> applyRoomProgress((float) value.getAnimatedValue()));
        animation.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator ended) {
                if (roomAnimation != ended) return;
                roomAnimation = null;
                if (finished != null) finished.run();
            }
        });
        animation.start();
    }

    private void applyRoomProgress(float progress) {
        roomProgress = progress;
        if (categories != null) categories.besideDrawer(progress > 0);
        dashboardScroll.setTranslationX(roomDirection * roomSurfaceWidth * progress);
        if (homeActions != null) homeActions.setTranslationX(roomDirection * roomActionsOffset * progress);
        roomDrawer.setTranslationX(roomDirection * roomSurfaceWidth * (progress - 1f));
    }

    private void removeRoomLayers(FrameLayout layers) {
        if (roomDismissArea != null) layers.removeView(roomDismissArea);
        if (roomDrawer != null) layers.removeView(roomDrawer);
        roomDismissArea = null;
        roomDrawer = null;
    }

    private View createRoomShade(boolean fromLeft) {
        int translucent = 0x80101722;
        var shade = new LinearLayout(activity);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        shade.setLayoutDirection(fromLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        var solid = new View(activity);
        solid.setBackgroundColor(translucent);
        shade.addView(solid, new LinearLayout.LayoutParams(roomDrawerWidth, -1));
        var gradient = new View(activity);
        gradient.setBackground(dithered(new GradientDrawable(
                fromLeft ? GradientDrawable.Orientation.LEFT_RIGHT : GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{translucent, 0x7d101722, 0x73101722, 0x60101722, 0x46101722,
                        0x2b101722, 0x14101722, 0x05101722, 0x00101722})));
        shade.addView(gradient, new LinearLayout.LayoutParams(roomFadeWidth, -1));
        return shade;
    }

    View headerAction(int label, int image, View.OnClickListener listener) {
        var header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        content.removeView(heading);
        header.setClipChildren(false);
        header.setClipToPadding(false);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        var title = new LinearLayout.LayoutParams(0, -2, 1f);
        title.setMarginEnd(dp(10));
        header.addView(heading, title);
        var action = cornerAction(label, image, listener);
        action.setElevation(0f);
        header.addView(action, new LinearLayout.LayoutParams(dp(48), dp(48)));
        content.addView(header, 0);
        return action;
    }

    View roomGuideAnchor() { return roomRail; }

    int roomHeadingInset() {
        if (dashboardScroll == null) return dp(18);
        int[] title = new int[2];
        int[] viewport = new int[2];
        heading.getLocationInWindow(title);
        dashboardScroll.getLocationInWindow(viewport);
        return Math.max(0, title[1] - viewport[1] + dashboardScroll.getScrollY());
    }

    boolean isRoomSwipeAtEdge(float screenX, boolean fromLeft) {
        if (dashboardScroll == null) return false;
        int[] location = new int[2];
        dashboardScroll.getLocationOnScreen(location);
        int left = location[0] - Math.round(dashboardScroll.getTranslationX());
        float distance = fromLeft ? screenX - left : left + dashboardScroll.getWidth() - screenX;
        return distance >= 0 && distance < dp(36);
    }

    void enableRoomSwipe(View.OnClickListener open, boolean phone) {
        ScrollView scroll = dashboardScroll;
        if (scroll == null) return;
        if (phone) {
            androidx.core.view.ViewCompat.addAccessibilityAction(scroll, activity.getString(R.string.home_rooms),
                    (view, arguments) -> {
                        open.onClick(view);
                        return true;
                    });
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            Runnable setEdge = () -> {
                int center = scroll.getHeight() / 3 + dp(24);
                int halfHeight = dp(80);
                int width = Math.min(dp(36), scroll.getWidth());
                boolean fromLeft = phone || scroll.getLayoutDirection() != View.LAYOUT_DIRECTION_RTL;
                int left = fromLeft ? 0 : scroll.getWidth() - width;
                scroll.setSystemGestureExclusionRects(java.util.List.of(new android.graphics.Rect(left,
                        Math.max(0, center - halfHeight), left + width,
                        Math.min(scroll.getHeight(), center + halfHeight))));
            };
            scroll.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom)
                    -> setEdge.run());
            scroll.post(setEdge);
        }
    }

    View settingsGuideAnchor() { return settingsGuideAnchor; }
    View addGuideAnchor() { return addGuideAnchor; }

    private View addCornerAction(int label, int image, View.OnClickListener listener, int gap) {
        var placement = new LinearLayout.LayoutParams(dp(50), dp(50));
        placement.setMarginStart(gap);
        View action = cornerAction(label, image, listener);
        action.setElevation(0f);
        homeActions.addView(action, placement);
        return action;
    }

    private android.widget.ImageButton cornerAction(int label, int image, View.OnClickListener listener) {
        var button = new android.widget.ImageButton(activity);
        button.setStateListAnimator(null);
        button.setOnClickListener(listener);
        button.setContentDescription(activity.getString(label));
        button.setTooltipText(activity.getString(label));
        button.setBackground(buttonBackground());
        button.setImageDrawable(actionIcon(image, 24));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setElevation(dp(2));
        return button;
    }

    void presetIcon(Button button, int image) {
        button.setCompoundDrawablePadding(dp(3));
        button.setCompoundDrawablesRelative(null, actionIcon(image, 20), null, null);
    }

    private Drawable actionIcon(int resource, int size) {
        Drawable icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, resource).mutate();
        icon.setBounds(0, 0, dp(size), dp(size));
        icon.setTintList(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{quickHome ? INK : Color.WHITE, quickHome ? Color.WHITE : INK}));
        return icon;
    }

    void showEntityTiles(LinearLayout grid, java.util.List<HomeAssistant.Device> devices,
                         java.util.function.Consumer<HomeAssistant.Device> selected,
                         java.util.function.BiConsumer<View, HomeAssistant.Device> menu,
                         java.util.function.BiConsumer<HomeAssistant.Device, HomeAssistant.Device> moved,
                         boolean dragEnabled) {
        int width = activity.getResources().getConfiguration().screenWidthDp;
        int columns = isTelevision() && width >= 720 ? 3 : width >= 1200 ? 4 : width >= 840 ? 3 : width >= 360 ? 2 : 1;
        var layout = new DeviceGridLayout(java.util.List.copyOf(devices), columns, dragEnabled);
        if (layout.equals(grid.getTag())) return;
        var previous = grid.getTag() instanceof DeviceGridLayout cached ? cached : null;
        grid.setTag(layout);
        if (previous != null && previous.columns == columns && previous.drag == dragEnabled
                && previous.devices.stream().map(HomeAssistant.Device::id).collect(java.util.stream.Collectors.toList())
                    .equals(devices.stream().map(HomeAssistant.Device::id).collect(java.util.stream.Collectors.toList()))) {
            for (int i = 0; i < devices.size(); i++) {
                if (previous.devices.get(i).equals(devices.get(i))) continue;
                var row = (LinearLayout) grid.getChildAt(i / columns);
                bindDeviceTile((LinearLayout) row.getChildAt(i % columns), devices.get(i), grid == unavailableSection, selected, menu, moved, dragEnabled);
            }
            return;
        }
        grid.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < devices.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(activity);
                row.setBaselineAligned(false);
                add(grid, row);
            }
            HomeAssistant.Device device = devices.get(i);
            var tile = new LinearLayout(activity);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(dp(10), dp(7), dp(10), dp(7));
            tile.setClipToOutline(true);
            tile.setFocusable(true);
            tile.setFocusableInTouchMode(isTelevision());
            tile.setTag(device.id());
            var icon = new ImageView(activity);
            icon.setDuplicateParentStateEnabled(true);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            var description = new LinearLayout(activity);
            description.setOrientation(LinearLayout.VERTICAL);
            description.setDuplicateParentStateEnabled(true);
            description.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            var descriptionPlacement = new LinearLayout.LayoutParams(0, -2, 1);
            descriptionPlacement.setMarginStart(dp(8));
            tile.addView(description, descriptionPlacement);
            var title = deviceTileText("", HomeVisual.LABEL_SP, 2);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            description.addView(title);
            var subtitle = deviceTileText("", HomeVisual.TILE_DETAIL_SP, 1);
            description.addView(subtitle);
            int textHeight = title.getLineHeight() * title.getMaxLines() + subtitle.getLineHeight();
            tile.setMinimumHeight(Math.max(dp(HomeVisual.TOUCH_TARGET),
                    textHeight + tile.getPaddingTop() + tile.getPaddingBottom()));
            bindDeviceTile(tile, device, grid == unavailableSection, selected, menu, moved, dragEnabled);
            if (menu != null && isTelevision()) bindRemoteLongPress(tile);
            LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % columns != 0) placement.setMarginStart(dp(8));
            row.addView(tile, placement);
            if (i == devices.size() - 1) {
                for (int missing = columns - i % columns - 1; missing > 0; missing--) {
                    var spacer = new LinearLayout.LayoutParams(0, 1, 1);
                    spacer.setMarginStart(dp(8));
                    row.addView(new View(activity), spacer);
                }
            }
        }
    }

    private static void bindRemoteLongPress(View tile) {
        tile.setOnKeyListener(new View.OnKeyListener() {
            private boolean holding;
            private boolean opened;
            private final Runnable hold = () -> {
                if (!holding || opened || !tile.isFocused() || !tile.hasWindowFocus()) return;
                opened = true;
                tile.setPressed(false);
                tile.performLongClick();
            };

            @Override public boolean onKey(View view, int code, android.view.KeyEvent event) {
                if (code != android.view.KeyEvent.KEYCODE_DPAD_CENTER && code != android.view.KeyEvent.KEYCODE_ENTER
                        && code != android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        holding = true;
                        opened = false;
                        view.setPressed(true);
                        view.postDelayed(hold, android.view.ViewConfiguration.getLongPressTimeout());
                    } else if (event.isLongPress()) hold.run();
                    return true;
                }
                if (event.getAction() != android.view.KeyEvent.ACTION_UP) return false;
                view.removeCallbacks(hold);
                view.setPressed(false);
                if (holding && !opened && !event.isCanceled() && view.isFocused()) view.performClick();
                holding = false;
                return true;
            }
        });
    }

    private record DeviceGridLayout(java.util.List<HomeAssistant.Device> devices, int columns, boolean drag) {}

    /** Grid shown under the "No disponibles" heading: its tiles don't repeat "No disponible". */
    LinearLayout unavailableSection;

    private void bindDeviceTile(LinearLayout tile, HomeAssistant.Device device, boolean underUnavailableHeading,
                                java.util.function.Consumer<HomeAssistant.Device> selected,
                                java.util.function.BiConsumer<View, HomeAssistant.Device> menu,
                                java.util.function.BiConsumer<HomeAssistant.Device, HomeAssistant.Device> moved,
                                boolean dragEnabled) {
        tile.setOnClickListener(view -> {
            if (!dragEnabled) selected.accept(device);
        });
        tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        boolean lock = device.id().startsWith("lock.");
        boolean mobile = device.id().startsWith("device_tracker.") || device.id().startsWith("person.");
        int type = lock ? R.string.home_device_lock : mobile ? R.string.home_device_mobile : R.string.home_device_generic;
        boolean kettle = device.kettle() != null;
        boolean robot = RobotVacuum.supports(device.id());
        boolean light = device.id().startsWith("light.");
        boolean unavailable = device.unavailable();
        Object unavailableStyle = tile.getTag(R.id.home_tile_unavailable_style);
        if (!Boolean.valueOf(unavailable).equals(unavailableStyle)) {
            tile.setBackground(deviceTileBackground(unavailable));
            tile.setTag(R.id.home_tile_unavailable_style, unavailable);
        }
        boolean alarm = HomeAssistant.isAlarm(device.id());
        setTileActivated(tile, (light || device.outlet()) && "on".equals(device.state())
                || alarm && AlarmPanel.active(device.state()));
        if (kettle) type = R.string.kettle_title;
        if (robot) type = R.string.robot_title;
        if (light) type = R.string.power_light;
        if (device.outlet()) type = R.string.power_outlet;
        if (device.smoke()) type = R.string.home_smoke;
        if (device.ring() != null) type = R.string.home_ring;
        if (alarm) type = R.string.alarm_title;
        int stateLabel = robot ? RobotVacuum.stateLabel(device.state()) : lock ? HomeActivity.deviceState(device.state()) : Appliance.state(device);
        String detail;
        if (unavailable) {
            detail = activity.getString(R.string.home_tile_unavailable);
        } else if (device.smoke()) {
            detail = activity.getString(HomeActivity.smokeState(device.state()));
        } else if (device.ring() != null) {
            detail = activity.getString(R.string.home_device_available);
        } else if (kettle) {
            detail = HomeAssistant.KETTLE_NOT_READ.equals(device.state())
                    ? "—"
                    : KettlePanel.display(activity, device.kettle().entities().get(Kettle.Control.CURRENT_TEMPERATURE));
        } else if (alarm) {
            detail = AlarmPanel.stateText(activity, device.state(), "");
        } else {
            detail = activity.getString(stateLabel == R.string.home_status_unavailable
                    ? R.string.home_device_available : stateLabel);
        }
        String descriptionText = activity.getString(R.string.home_tile_description, activity.getString(type), device.label(), detail);
        if (!descriptionText.contentEquals(tile.getContentDescription() == null ? "" : tile.getContentDescription())) {
            tile.setContentDescription(descriptionText);
        }

        var icon = (ImageView) tile.getChildAt(0);
        int iconId = device.smoke() ? R.drawable.ic_home_smoke
                : device.ring() != null ? R.drawable.ic_home_ring : lock ? lockIcon(device.state())
                : mobile ? R.drawable.ic_home_phone : kettle ? R.drawable.ic_home_kettle
                : robot ? R.drawable.ic_home_robot : light ? R.drawable.ic_home_bulb : device.outlet() ? R.drawable.ic_home_outlet
                : alarm ? (AlarmPanel.active(device.state()) ? R.drawable.ic_alarm_armed : R.drawable.ic_shield)
                : Appliance.icon(device);
        if (!Integer.valueOf(iconId).equals(icon.getTag())) {
            icon.setTag(iconId);
            var drawable = actionIcon(iconId, 20);
            if (quickHome) drawable.setTintList(ColorStateList.valueOf(Color.WHITE));
            icon.setImageDrawable(drawable);
        }
        var description = (LinearLayout) tile.getChildAt(1);
        updateText((TextView) description.getChildAt(0), device.label());
        var subtitle = (TextView) description.getChildAt(1);
        boolean repeated = unavailable && underUnavailableHeading;
        subtitle.setVisibility(repeated ? View.GONE : View.VISIBLE);
        fadeText(subtitle, repeated ? "" : detail);
        if (menu != null) bindTileDrag(tile, device, HomeAssistant.Device.class, menu, moved, dragEnabled);
    }

    private <T> void bindTileDrag(View tile, T item, Class<T> type,
                                  java.util.function.BiConsumer<View, T> menu,
                                  java.util.function.BiConsumer<T, T> moved, boolean dragEnabled) {
        tile.setOnLongClickListener(view -> {
            if (!dragEnabled || moved == null || isTelevision() || !view.isInTouchMode()) {
                menu.accept(view, item);
                return true;
            }
            return view.startDragAndDrop(android.content.ClipData.newPlainText("", ""),
                    new View.DragShadowBuilder(view), item, 0);
        });
        tile.setOnDragListener(!dragEnabled || moved == null ? null : (view, event) -> {
            if (!type.isInstance(event.getLocalState())) return false;
            if (event.getAction() == android.view.DragEvent.ACTION_DROP) {
                T source = type.cast(event.getLocalState());
                if (!source.equals(item)) view.post(() -> moved.accept(source, item));
            }
            return true;
        });
    }

    static final class EqualHeightRow extends LinearLayout {
        EqualHeightRow(android.content.Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setBaselineAligned(false);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int height = getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && child.getLayoutParams().height == LayoutParams.WRAP_CONTENT
                        && child.getMeasuredHeight() < height) {
                    child.measure(MeasureSpec.makeMeasureSpec(child.getMeasuredWidth(), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                }
            }
        }
    }

    private TextView deviceTileText(String label, int size, int lines) {
        var text = new TextView(activity);
        text.setText(label);
        text.setTextSize(size);
        text.setMaxLines(lines);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.setIncludeFontPadding(false);
        text.setDuplicateParentStateEnabled(true);
        // On the quick panel a focused tile keeps its dark fill and gets a ring, so its text stays white.
        text.setTextColor(quickHome ? ColorStateList.valueOf(Color.WHITE)
                : new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{Color.WHITE, INK}));
        return text;
    }

    private static int lockIcon(String state) {
        return "unlocked".equals(state) || "open".equals(state)
                ? R.drawable.ic_home_lock_open : R.drawable.ic_home_lock;
    }

    void showDeviceBattery(String battery) {
        var metric = new TextView(activity);
        var reading = battery.isBlank() ? activity.getString(R.string.home_tile_unavailable) : battery;
        metric.setText(activity.getString(R.string.power_label_detail,
                activity.getString(R.string.home_ring_battery), reading));
        metric.setTextSize(HomeVisual.LABEL_SP);
        metric.setTextColor(quickHome ? Color.WHITE : HomeVisual.INK);
        metric.setGravity(Gravity.CENTER);
        var icon = actionIcon(R.drawable.ic_robot_battery, 18);
        icon.setTint(quickHome ? Color.WHITE : HomeVisual.INK);
        metric.setCompoundDrawablesRelative(icon, null, null, null);
        metric.setCompoundDrawablePadding(dp(HomeVisual.CONTROL_GAP));
        var position = new LinearLayout.LayoutParams(-2, -2);
        position.gravity = Gravity.CENTER_HORIZONTAL;
        position.topMargin = dp(HomeVisual.CONTROL_GAP);
        content.addView(metric, position);
    }

    void showLockStatus(String state) {
        var label = status();
        label.setText(HomeActivity.deviceState(state));
        var placement = (LinearLayout.LayoutParams) label.getLayoutParams();
        placement.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        placement.gravity = Gravity.CENTER_HORIZONTAL;
        label.setLayoutParams(placement);
        label.setCompoundDrawablePadding(dp(8));
        label.setCompoundDrawablesRelative(actionIcon(lockIcon(state), 20), null, null, null);
    }

    void showQuickHome() {
        updateBackContrast(true);
        var scroll = new ScrollView(activity);
        // When a sheet is taller than the screen (TV), fade the last row instead of cutting it.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(32));
        scroll.setBackground(quickHomeBackground());
        content.setPadding(dp(14), dp(12), dp(14), dp(12));
        heading.setTextSize(28);
        scroll.addView(content);
        activity.setContentView(scroll);
        var window = activity.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(0f);
        int width = activity.getResources().getConfiguration().screenWidthDp;
        int panelWidth = dp(Math.min(520, width - 48));
        var attributes = window.getAttributes();
        // A launcher button that opens this passes its own bounds (Intent.setSourceBounds): drop down right under it.
        android.graphics.Rect anchor = activity.getIntent() != null ? activity.getIntent().getSourceBounds() : null;
        if (anchor != null && !anchor.isEmpty()) {
            int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
            window.setGravity(Gravity.TOP | Gravity.START);
            boolean rtl = content.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int center = rtl ? screenWidth - anchor.centerX() : anchor.centerX();
            attributes.x = Math.max(dp(24), Math.min(center + dp(48) - panelWidth,
                    screenWidth - panelWidth - dp(24)));
            attributes.y = anchor.bottom + dp(12);
        } else {
            window.setGravity(Gravity.TOP | Gravity.END);
            attributes.x = dp(48);
            attributes.y = dp(76);
        }
        window.setAttributes(attributes);
        window.setLayout(panelWidth, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Long, dark gradients show visible steps on TVs unless they are dithered. */
    @SuppressWarnings("deprecation")
    private static GradientDrawable dithered(GradientDrawable gradient) {
        gradient.setDither(true);
        return gradient;
    }

    private Drawable quickHomeBackground() {
        var background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff2a2a2e, 0xff161618});
        dithered(background);
        background.setCornerRadius(dp(20));
        background.setStroke(dp(1), 0x33ffffff);
        return background;
    }

    HorizontalScrollView sensorStrip(LinearLayout row) {
        var strip = new PillStrip(activity, row, isTelevision()) {
            @Override public boolean dispatchDragEvent(android.view.DragEvent event) {
                if (event.getAction() == android.view.DragEvent.ACTION_DRAG_LOCATION
                        && event.getLocalState() instanceof HomeAssistant.Sensor) {
                    if (event.getX() < dp(24)) scrollBy(-dp(12), 0);
                    else if (event.getX() > getWidth() - dp(24)) scrollBy(dp(12), 0);
                }
                return super.dispatchDragEvent(event);
            }
        };
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        strip.setLayoutParams(sectionContentPlacement());
        return configureStrip(strip, row);
    }

    private HorizontalScrollView configureStrip(HorizontalScrollView strip, LinearLayout row) {
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(row, new FrameLayout.LayoutParams(-2, -2));
        return strip;
    }

    /** Opens a sensor's history when its reading is tapped; null keeps the short toast. */
    java.util.function.Consumer<HomeAssistant.Sensor> sensorOpener;

    void showSensorReadings(LinearLayout row, java.util.List<HomeAssistant.Sensor> sensors,
                            java.util.function.BiConsumer<View, HomeAssistant.Sensor> menu,
                            java.util.function.BiConsumer<HomeAssistant.Sensor, HomeAssistant.Sensor> moved,
                            boolean dragEnabled) {
        var ids = sensors.stream().map(HomeAssistant.Sensor::id).collect(java.util.stream.Collectors.toList());
        boolean reuse = ids.equals(row.getTag());
        if (!reuse) {
            row.setTag(ids);
            row.removeAllViews();
        }
        var number = java.text.NumberFormat.getNumberInstance(activity.getResources()
                .getConfiguration().getLocales().get(0));
        number.setMaximumFractionDigits(2);
        for (int i = 0; i < sensors.size(); i++) {
            var sensor = sensors.get(i);
            TextView reading;
            if (reuse) reading = (TextView) row.getChildAt(i);
            else {
                reading = new TextView(activity);
                reading.setTag(sensor.id());
                reading.setTextColor(HomeVisual.SENSOR_INK);
                reading.setTextSize(13);
                reading.setGravity(Gravity.CENTER_VERTICAL);
                reading.setSingleLine(true);
                reading.setMinHeight(dp(40));
                reading.setPaddingRelative(dp(8), 0, dp(8), 0);
                reading.setFocusable(true);
                var background = new StateListDrawable();
                float radius = dp(HomeVisual.PILL_RADIUS);
                var focused = shape(HomeVisual.SENSOR_SURFACE, radius);
                focused.setStroke(dp(2), HomeVisual.SENSOR_INK);
                background.addState(new int[]{android.R.attr.state_focused}, focused);
                background.addState(new int[0], shape(HomeVisual.SENSOR_SURFACE, radius));
                reading.setBackground(background);
                var placement = new LinearLayout.LayoutParams(-2, -2);
                if (i != 0) placement.setMarginStart(dp(6));
                row.addView(reading, placement);
                if (isTelevision()) bindRemoteLongPress(reading);
            }
            String value = switch (sensor.deviceClass()) {
                case "carbon_monoxide" -> "CO · ";
                case "carbon_dioxide" -> "CO₂ · ";
                case "nitrogen_dioxide" -> "NO₂ · ";
                default -> "";
            } + sensorReading(sensor, number);
            String description = activity.getString(R.string.home_sensor_reading, sensor.label(), value);
            updateText(reading, value);
            reading.setContentDescription(description);
            int iconId = sensorIcon(sensor);
            if (!Integer.valueOf(iconId).equals(reading.getTag(R.id.home_sensor_icon))) {
                var icon = actionIcon(iconId, 17);
                icon.setTint(HomeVisual.SENSOR_INK);
                reading.setCompoundDrawablesRelative(icon, null, null, null);
                reading.setCompoundDrawablePadding(dp(6));
                reading.setTag(R.id.home_sensor_icon, iconId);
            }
            reading.setOnClickListener(view -> {
                if (dragEnabled) return;
                if (sensorOpener != null) sensorOpener.accept(sensor);
                else android.widget.Toast.makeText(activity, description, android.widget.Toast.LENGTH_SHORT).show();
            });
            bindTileDrag(reading, sensor, HomeAssistant.Sensor.class, menu, moved, dragEnabled);
        }
    }

    private static int sensorIcon(HomeAssistant.Sensor sensor) {
        return switch (sensor.deviceClass()) {
            case "temperature" -> R.drawable.ic_sensor_temperature;
            case "humidity" -> R.drawable.ic_sensor_humidity;
            case "pm1", "pm25", "pm10" -> R.drawable.ic_sensor_particles;
            case "carbon_monoxide", "carbon_dioxide", "nitrogen_dioxide", "radon" -> R.drawable.ic_weather_cloud;
            default -> switch (sensor.unit()) {
                case "°C", "°F", "K" -> R.drawable.ic_sensor_temperature;
                case "%" -> R.drawable.ic_sensor_humidity;
                case "µg/m³", "μg/m³" -> R.drawable.ic_sensor_particles;
                case "ppm", "ppb" -> R.drawable.ic_weather_cloud;
                default -> R.drawable.ic_home_wind;
            };
        };
    }

    private String sensorReading(HomeAssistant.Sensor sensor, java.text.NumberFormat number) {
        if (!Double.isFinite(sensor.value())) return activity.getString(R.string.home_tile_unavailable);
        String reading = number.format(sensor.value());
        return sensor.unit().isBlank() ? reading : reading + " " + sensor.unit();
    }

    void showQuickHomeSensors(LinearLayout grid, java.util.List<HomeAssistant.Sensor> sensors) {
        int columns = 2;
        var ids = sensors.stream().map(HomeAssistant.Sensor::id).collect(java.util.stream.Collectors.toList());
        var layout = java.util.List.of(ids, columns);
        boolean reuse = layout.equals(grid.getTag());
        if (!reuse) {
            grid.setTag(layout);
            grid.removeAllViews();
        }
        var number = java.text.NumberFormat.getNumberInstance(activity.getResources()
                .getConfiguration().getLocales().get(0));
        number.setMaximumFractionDigits(2);
        LinearLayout row = null;
        for (int i = 0; i < sensors.size(); i++) {
            int column = i % columns;
            if (column == 0) {
                if (reuse) row = (LinearLayout) grid.getChildAt(i / columns);
                else {
                    row = new EqualHeightRow(activity);
                    add(grid, row);
                }
            }
            var sensor = sensors.get(i);
            TextView tile;
            if (reuse) {
                tile = (TextView) row.getChildAt(column);
            } else {
                tile = new TextView(activity);
                tile.setTag(sensor.id());
                tile.setTextColor(HomeVisual.SENSOR_INK);
                tile.setTextSize(15);
                tile.setGravity(Gravity.CENTER_VERTICAL);
                tile.setMinHeight(dp(58));
                tile.setPadding(dp(12), dp(8), dp(12), dp(8));
                tile.setBackground(shape(HomeVisual.SENSOR_SURFACE));
                var placement = new LinearLayout.LayoutParams(0, -2, 1);
                if (column > 0) placement.setMarginStart(dp(8));
                row.addView(tile, placement);
            }
            updateText(tile, activity.getString(R.string.home_sensor_tile, sensor.label(),
                    sensorReading(sensor, number)));
        }
        if (!reuse && row != null && sensors.size() % columns != 0) {
            var space = new LinearLayout.LayoutParams(0, 0, 1);
            space.setMarginStart(dp(8));
            row.addView(new android.widget.Space(activity), space);
        }
    }

    void showCameraTiles(LinearLayout grid, java.util.List<HomeAssistant.Camera> cameras,
                         java.util.function.Consumer<HomeAssistant.Camera> onOpen,
                         java.util.function.BiConsumer<View, HomeAssistant.Camera> menu) {
        var ids = cameras.stream().map(HomeAssistant.Camera::id).collect(java.util.stream.Collectors.toList());
        boolean reuse = ids.equals(grid.getTag());
        if (!reuse) {
            grid.setTag(ids);
            grid.removeAllViews();
        }
        for (int i = 0; i < cameras.size(); i++) {
            var camera = cameras.get(i);
            Button tile;
            if (reuse) tile = (Button) grid.getChildAt(i);
            else {
                tile = control(0, null);
                tile.setFocusableInTouchMode(isTelevision());
                tile.setTag(camera.id());
                add(grid, tile);
            }
            updateText(tile, camera.available() ? camera.label() : activity.getString(R.string.home_camera_offline, camera.label()));
            tile.setOnClickListener(view -> onOpen.accept(camera));
            tile.setOnLongClickListener(view -> {
                menu.accept(view, camera);
                return true;
            });
        }
    }

    static void updateText(TextView view, CharSequence text) {
        if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    /** Swaps a live value with a short fade, so a state change reads as an update rather than a redraw. */
    static void fadeText(TextView view, CharSequence text) {
        // Compare with the value already on its way in, if a fade is running.
        CharSequence shown = view.getTag(R.id.home_tile_fade_text) instanceof CharSequence pending ? pending : view.getText();
        if (android.text.TextUtils.equals(shown, text)) return;
        if (!view.isAttachedToWindow() || !view.isShown() || view.getText().length() == 0
                || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            view.animate().cancel();
            view.setTag(R.id.home_tile_fade_text, null);
            view.setAlpha(1f);
            updateText(view, text);
            return;
        }
        view.setTag(R.id.home_tile_fade_text, text);
        view.animate().cancel();
        view.animate().alpha(0f).setDuration(90).withEndAction(() -> {
            view.setTag(R.id.home_tile_fade_text, null);
            view.setText(text);
            view.animate().alpha(1f).setDuration(140).start();
        }).start();
    }

    private boolean isTelevision() {
        int mode = activity.getResources().getConfiguration().uiMode;
        return (mode & android.content.res.Configuration.UI_MODE_TYPE_MASK)
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
    }


    void formInput(View field) {
        add(content, field);
        if (field instanceof TextView text) {
            text.setTextColor(INK);
            text.setHintTextColor(0xff58515c);
        }
        field.setBackgroundTintList(ColorStateList.valueOf(INK_BLUE));
    }

    private Button control(int label, View.OnClickListener listener) {
        if (label == R.string.setup_guide_back) {
            Button back = backButton(activity, darkBackSurface, listener);
            // Full pages are aligned to the start; a centred "Volver" there floats on its own.
            if (!centered) back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            backButtons.add(back);
            return back;
        }
        Button button = new Button(activity);
        if (label != 0) button.setText(label);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setTextSize(17);
        button.setGravity(centered ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        button.setMinHeight(dp(56));
        button.setPadding(dp(18), dp(10), dp(18), dp(10));
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}};
        button.setBackground(buttonBackground());
        button.setTextColor(new ColorStateList(states, quickHome ? new int[]{0xffa4a4ab, INK, Color.WHITE} : new int[]{0xff625a56, Color.WHITE, INK}));
        button.setOnClickListener(listener);
        return settingsLayout ? compactSetting(button) : button;
    }

    static Button backButton(Activity activity, boolean darkSurface, View.OnClickListener listener) {
        float density = activity.getResources().getDisplayMetrics().density;
        var button = new Button(activity);
        button.setText(R.string.setup_guide_back);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setMinHeight(HomeVisual.dp(activity, HomeVisual.TOUCH_TARGET));
        int side = Math.round(12 * density);
        int vertical = Math.round(6 * density);
        button.setPaddingRelative(side, vertical, side, vertical);
        button.setStateListAnimator(null);
        button.setOnClickListener(listener);
        applyBackContrast(button, darkSurface);
        return button;
    }

    static Button backButton(Activity activity, HomeVisual visual, View.OnClickListener listener) {
        var button = backButton(activity, false, listener);
        button.setTextColor(visual.controlText(false));
        button.setBackground(visual.controlBackground(false, false, HomeVisual.SHEET_RADIUS));
        return button;
    }

    private void updateBackContrast(boolean darkSurface) {
        if (darkBackSurface == darkSurface) return;
        darkBackSurface = darkSurface;
        for (Button button : backButtons) applyBackContrast(button, darkSurface);
    }

    private static void applyBackContrast(Button button, boolean darkSurface) {
        float density = button.getResources().getDisplayMetrics().density;
        int textColor = darkSurface ? Color.WHITE : HomeVisual.NAVY;
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{darkSurface ? 0xffb8c2d4 : HomeVisual.MUTED, textColor}));
        var focused = new GradientDrawable();
        focused.setColor(darkSurface ? 0x26ffffff : 0x0d0f1b35);
        focused.setCornerRadius(HomeVisual.SHEET_RADIUS * density);
        focused.setStroke(Math.round(2 * density), darkSurface ? 0xffcadcf3 : INK_BLUE);
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused}, focused);
        states.addState(new int[0], shape(Color.TRANSPARENT, HomeVisual.SHEET_RADIUS * density));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(darkSurface ? 0x33ffffff : 0x220f1b35), states, shape(Color.WHITE, HomeVisual.SHEET_RADIUS * density)));
    }

    private RippleDrawable deviceTileBackground(boolean unavailable) {
        int resting = unavailable ? (quickHome ? 0xff414c60 : 0xffd5deeb)
                : (quickHome ? 0x18ffffff : HomeVisual.LIGHT_CONTROL_SURFACE);
        // One shape whose colour follows the tile's state. A StateListDrawable cross-fade drew the
        // old and new shapes half transparent at the same time, so the tile seemed to vanish for a
        // moment whenever a light switched; the switch is now animated in setTileActivated.
        var fill = shape(resting);
        fill.setColor(new ColorStateList(new int[][]{
                {android.R.attr.state_activated, android.R.attr.state_focused},
                {android.R.attr.state_focused},
                {android.R.attr.state_activated},
                {}},
                new int[]{quickHome ? 0xff7a5a36 : 0xff70491e, quickHome ? 0x33ffffff : INK_BLUE,
                        quickHome ? 0xff5d452b : 0xffffe0ac, resting}));
        if (quickHome) {
            // A white block washed the tile's text out on TV; mark focus with a ring instead.
            fill.setStroke(dp(2), new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                    new int[]{Color.WHITE, Color.TRANSPARENT}));
        }
        return new RippleDrawable(ColorStateList.valueOf(0x33416191), fill, null);
    }

    /** Switches a tile on or off, blending its colour so it never flashes or turns see-through. */
    private static void setTileActivated(View tile, boolean activated) {
        if (tile.isActivated() == activated) return;
        GradientDrawable fill = tile.getBackground() instanceof RippleDrawable ripple
                && ripple.getNumberOfLayers() > 0 && ripple.getDrawable(0) instanceof GradientDrawable shape ? shape : null;
        ColorStateList colors = fill == null ? null : fill.getColor();
        if (tile.getTag(R.id.home_tile_color_animation) instanceof android.animation.ValueAnimator running) {
            running.cancel();
        }
        if (colors == null || !tile.isAttachedToWindow() || !tile.isShown()) {
            tile.setActivated(activated);
            return;
        }
        int from = colors.getColorForState(tile.getDrawableState(), colors.getDefaultColor());
        tile.setActivated(activated);
        int to = colors.getColorForState(tile.getDrawableState(), colors.getDefaultColor());
        if (from == to) return;
        var animation = android.animation.ValueAnimator.ofArgb(from, to);
        animation.setDuration(160);
        animation.addUpdateListener(update -> fill.setColor((int) update.getAnimatedValue()));
        animation.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator ended) {
                fill.setColor(colors);
                tile.setTag(R.id.home_tile_color_animation, null);
            }
        });
        tile.setTag(R.id.home_tile_color_animation, animation);
        animation.start();
    }

    private RippleDrawable buttonBackground() {
        int[] fills = quickHome ? new int[]{0xff303035, 0xfff5f5f5, 0x18ffffff}
                : new int[]{0xffe6ded5, INK_BLUE, HomeVisual.LIGHT_CONTROL_SURFACE};
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_focused}, {}};
        StateListDrawable background = new StateListDrawable();
        for (int i = 0; i < states.length; i++) background.addState(states[i], shape(fills[i]));
        return new RippleDrawable(ColorStateList.valueOf(0x33416191), background, null);
    }

    void showDialog(android.app.Dialog dialog) {
        updateBackContrast(quickHome);
        ScrollView scroll = new ScrollView(activity);
        // When a sheet is taller than the screen (TV), fade the last row instead of cutting it.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(32));
        scroll.setBackground(quickHome ? quickHomeBackground() : shape(PAPER));
        scroll.setClipToOutline(true);
        scroll.addView(content);
        dialog.setContentView(scroll);
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            var screen = activity.getResources().getConfiguration();
            sizeDialog(window, scroll, dp(Math.min(550, screen.screenWidthDp - 48)),
                    dp(screen.screenHeightDp - 64));
        }
        dialog.show();
    }

    void showCompactActivity() {
        content.setPadding(dp(20),dp(HomeVisual.PAGE_INSET),dp(20),dp(HomeVisual.PAGE_INSET));
        heading.setTextSize(23);
        var scroll = new ScrollView(activity);
        scroll.setBackground(shape(PAPER));
        scroll.setClipToOutline(true);
        scroll.addView(content);
        activity.setContentView(scroll);
        var window = activity.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(0.24f);
        var screen = activity.getResources().getConfiguration();
        window.setLayout(dp(Math.min(360,screen.screenWidthDp-32)),android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        activity.setFinishOnTouchOutside(true);
    }

    void showCompactDialog(android.app.Dialog dialog) {
        showCompactDialog(dialog, 23);
    }

    void showCompactDialog(android.app.Dialog dialog, int headingSize) {
        showCompactDialog(dialog, headingSize, 0);
    }

    void showCompactDialog(android.app.Dialog dialog, int headingSize, int fixedHeightDp) {
        updateBackContrast(quickHome);
        content.setPadding(dp(20), dp(16), dp(20), dp(16));
        heading.setTextSize(headingSize);
        var scroll = new ScrollView(activity);
        compactDialogScroll = scroll;
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(32));
        scroll.setBackground(quickHome ? quickHomeBackground() : shape(PAPER));
        scroll.setClipToOutline(true);
        scroll.addView(content);
        dialog.setContentView(scroll);
        var window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setDimAmount(0.24f);
            if (fixedHeightDp > 0) {
                var screen = activity.getResources().getConfiguration();
                window.setLayout(dp(Math.min(360, screen.screenWidthDp - 32)),
                        dp(Math.min(fixedHeightDp, screen.screenHeightDp - 40)));
            } else {
                resizeCompactDialog(dialog);
            }
        }
        dialog.show();
    }

    void resizeCompactDialog(android.app.Dialog dialog) {
        var window = dialog.getWindow();
        var scroll = compactDialogScroll;
        if (window == null || scroll == null) return;
        var screen = activity.getResources().getConfiguration();
        sizeDialog(window, scroll, dp(Math.min(360, screen.screenWidthDp - 32)),
                dp(screen.screenHeightDp - 40));
    }

    private void sizeDialog(android.view.Window window, ScrollView scroll, int width, int maxHeight) {
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(scroll.getMeasuredHeight(), maxHeight);
        var current = window.getAttributes();
        if (current.width != width || current.height != height) window.setLayout(width, height);
    }

    void menuDivider(LinearLayout parent) {
        var line = new View(activity);
        line.setBackgroundColor(androidx.core.graphics.ColorUtils.setAlphaComponent(INK_BLUE, 48));
        var size = new LinearLayout.LayoutParams(-1, dp(1));
        size.setMargins(dp(12), dp(8), dp(12), 0);
        parent.addView(line, size);
    }

    Button compactAction(LinearLayout parent, int label, View.OnClickListener listener) {
        Button button = control(label, listener);
        if (label != R.string.setup_guide_back) {
            button.setTextSize(15);
            button.setMinHeight(dp(48));
            button.setPadding(dp(8), dp(5), dp(8), dp(5));
        }
        if (parent.getOrientation() == LinearLayout.VERTICAL) {
            add(parent, button);
        } else {
            var rowItem = new LinearLayout.LayoutParams(0, -2, 1f);
            if (parent.getChildCount() != 0) rowItem.setMarginStart(dp(8));
            parent.addView(button, rowItem);
        }
        return button;
    }

    <T> void showMenuTiles(LinearLayout grid, java.util.List<T> items,
                                  java.util.function.Function<T, String> label,
                                  java.util.function.Consumer<T> select) {
        showMenuTiles(grid, items, label, select, null);
    }

    /** Tiles with one of the app's line icons above a name and a short detail line. */
    <T> void showMenuTiles(LinearLayout grid, java.util.List<T> items,
                                  java.util.function.Function<T, String> label,
                                  java.util.function.Consumer<T> select,
                                  java.util.function.ToIntFunction<T> icon) {
        grid.removeAllViews();
        var screen = activity.getResources().getConfiguration();
        int columns = screen.screenWidthDp >= 720 ? 3 : screen.screenWidthDp >= 320 && screen.fontScale <= 1.3f ? 2 : 1;
        for (int first = 0; first < items.size(); first += columns) {
            var row = new EqualHeightRow(activity);
            var position = new LinearLayout.LayoutParams(-1, -2);
            position.topMargin = dp(8);
            grid.addView(row, position);
            for (int column = 0; column < columns; column++) {
                int index = first + column;
                if (index >= items.size()) {
                    var spacer = new LinearLayout.LayoutParams(0, 0, 1f);
                    if (column > 0) spacer.setMarginStart(dp(8));
                    row.addView(new View(activity), spacer);
                    continue;
                }
                T item = items.get(index);
                Button tile = compactAction(row, 0, view -> select.accept(item));
                tile.setText(label.apply(item));
                tile.setMinHeight(dp(62));
                if (icon != null) {
                    tile.setCompoundDrawablesRelative(null, actionIcon(icon.applyAsInt(item), 24), null, null);
                    tile.setCompoundDrawablePadding(dp(6));
                    tile.setGravity(Gravity.CENTER);
                    tile.setPadding(dp(8), dp(12), dp(8), dp(10));
                }
                tile.setFocusableInTouchMode(isTelevision());
            }
        }
    }

    Button automationField(int label, View.OnClickListener listener) {
        Button field = compactAction(content, label, listener);
        field.setPaddingRelative(dp(HomeVisual.PAGE_INSET), 0, dp(HomeVisual.PAGE_INSET), 0);
        return field;
    }

    void automationSave(View.OnClickListener listener) {
        var save = primaryAction(R.string.automation_save, listener);
        save.setGravity(Gravity.CENTER);
        save.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        save.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        ((LinearLayout.LayoutParams) save.getLayoutParams()).topMargin = dp(HomeVisual.PAGE_INSET);
    }

    void advancedEditor(View.OnClickListener listener) {
        var button = backButton(activity, darkBackSurface, listener);
        button.setText(R.string.automation_advanced);
        button.setTextSize(15);
        button.setGravity(Gravity.CENTER);
        backButtons.add(button);
        add(content, button);
    }

    void addAutomationStep(int label, View.OnClickListener action) {
        var visual = HomeVisual.cream(activity);
        var add = compactAction(content, label, action);
        add.setText(activity.getString(R.string.automation_add_trigger_action, activity.getString(label)));
        add.setContentDescription(activity.getString(label));
        add.setTextColor(visual.controlText(false));
        int inset = dp(HomeVisual.TOUCH_TARGET - HomeVisual.COMPACT_PILL_HEIGHT) / 2;
        add.setBackground(new android.graphics.drawable.InsetDrawable(
                visual.controlBackground(false, true, HomeVisual.PILL_RADIUS), 0, inset, 0, inset));
        add.setMinHeight(dp(HomeVisual.TOUCH_TARGET));
        add.setMinWidth(0);
        add.setMinimumWidth(0);
        add.setPaddingRelative(dp(HomeVisual.PAGE_INSET), 0, dp(HomeVisual.PAGE_INSET), 0);
        add.getLayoutParams().width = LinearLayout.LayoutParams.WRAP_CONTENT;
    }

    void automationGrid(LinearLayout grid, java.util.List<View> cards) {
        grid.removeAllViews();
        var screen = activity.getResources().getConfiguration();
        int columns = screen.screenWidthDp >= 720 ? 3 :
                screen.screenWidthDp >= 350 && screen.fontScale <= 1.3f ? 2 : 1;
        for (int first = 0; first < cards.size(); first += columns) {
            var row = new EqualHeightRow(activity);
            add(grid, row);
            for (int col = 0; col < columns; col++) {
                int index = first + col;
                var cell = new LinearLayout.LayoutParams(0, -2, 1f);
                if (col > 0) cell.setMarginStart(dp(HomeVisual.CONTROL_GAP));
                if (index >= cards.size()) cell.height = 0;
                View card = index < cards.size() ? cards.get(index) : new View(activity);
                if (card.getParent() instanceof LinearLayout old) old.removeView(card);
                row.addView(card, cell);
            }
        }
    }

    View automationTile(HomeAssistant.AutomationEntity item, Runnable edit,
                       Runnable manage, java.util.function.Consumer<android.widget.CompoundButton> toggle) {
        return automationTile(item, 0, edit, manage, toggle);
    }

    /** {@code detail} replaces the state line when not 0; the switch still shows the state. */
    View automationTile(HomeAssistant.AutomationEntity item, int detail, Runnable edit,
                       Runnable manage, java.util.function.Consumer<android.widget.CompoundButton> toggle) {
        var visual = HomeVisual.cream(activity);
        var card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(visual.shape(visual.surface, HomeVisual.TILE_RADIUS, Color.TRANSPARENT));
        card.setClipToOutline(true);
        var text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.TOP);
        text.setPaddingRelative(dp(HomeVisual.SECTION_GAP), dp(HomeVisual.CONTROL_GAP), dp(HomeVisual.SECTION_GAP), 0);
        text.setMinimumHeight(dp(HomeVisual.TOUCH_TARGET));
        text.setBackground(visual.controlBackground(false, false, HomeVisual.TILE_RADIUS));
        text.setFocusable(true);
        text.setOnClickListener(v -> edit.run());
        // Every card reserves two title lines so all automation cards share one size.
        // A card with its own detail text takes the second line for that text instead.
        int titleLines = detail != 0 ? 1 : 2;
        var title = deviceTileText(item.label(), HomeVisual.LABEL_SP, titleLines);
        title.setMinLines(titleLines);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(visual.ink);
        text.addView(title);
        var state = deviceTileText(activity.getString(detail != 0 ? detail : switch (item.state()) {
            case "on" -> R.string.automation_enabled;
            case "off" -> R.string.automation_disabled;
            default -> R.string.automation_unavailable;
        }), HomeVisual.TILE_DETAIL_SP, detail != 0 ? 2 : 1);
        if (detail != 0) state.setMinLines(2);
        state.setTextColor(visual.muted);
        text.addView(state);
        text.setContentDescription(item.label() + " · " + state.getText());
        card.addView(text, new LinearLayout.LayoutParams(-1, -2, 1));
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(HomeVisual.SECTION_GAP), 0, dp(4), 0);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));

        var theme = new ContextThemeWrapper(activity, com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        var enabled = new com.google.android.material.materialswitch.MaterialSwitch(theme);
        enabled.setChecked("on".equals(item.state()));
        enabled.setEnabled(enabled.isChecked() || "off".equals(item.state()));
        enabled.setContentDescription(item.label());
        enabled.setBackground(visual.controlBackground(false, false, HomeVisual.PILL_RADIUS));
        int[][] states = {{android.R.attr.state_checked}, {}};
        enabled.setThumbTintList(new ColorStateList(states, new int[]{visual.onPrimary, visual.muted}));
        enabled.setTrackTintList(new ColorStateList(states, new int[]{visual.primary, visual.tonal}));
        enabled.setOnCheckedChangeListener((button, checked) -> {
            if (checked != "on".equals(item.state())) toggle.accept(enabled);
        });
        row.addView(enabled, new LinearLayout.LayoutParams(-2, dp(HomeVisual.TOUCH_TARGET)));

        row.addView(new android.widget.Space(activity), new LinearLayout.LayoutParams(0, 0, 1));
        var options = new android.widget.ImageButton(activity);
        var icon = actionIcon(R.drawable.ic_home_more, 20);
        icon.setTint(visual.ink);
        options.setImageDrawable(icon);
        options.setBackground(visual.controlBackground(false, false, HomeVisual.PILL_RADIUS));
        options.setContentDescription(activity.getString(R.string.home_settings) + " · " + item.label());
        options.setOnClickListener(view -> manage.run());
        row.addView(options, new LinearLayout.LayoutParams(dp(HomeVisual.TOUCH_TARGET), dp(HomeVisual.TOUCH_TARGET)));
        return card;
    }

    void fullPageInput(View field) {
        formInput(field);
        field.setBackgroundTintList(null);
        field.setBackground(shape(0xfff8f3ec));
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
    }

    void show() {
        show(activity instanceof HomeActivity home ? home.savedBackdrop() : 0);
    }

    void show(int landscape) {
        show(landscape, false);
    }

    void showFullPage() {
        show(activity instanceof HomeActivity home ? home.savedBackdrop() : 0, true);
    }

    private void show(int landscape, boolean fullPage) {
        updateBackContrast(landscape != 0 && (!centered || fullPage));
        ScrollView scroll = new EdgeScrollView(activity);
        scroll.setBackgroundColor(PAPER);
        scroll.setFillViewport(true);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            applySafeArea(view, insets);
            return insets;
        });
        // A reused wallpaper may already have received the window insets.
        // Match it before measuring the first frame, then track changes normally.
        var currentInsets = androidx.core.view.ViewCompat.getRootWindowInsets(activity.getWindow().getDecorView());
        if (currentInsets != null) applySafeArea(scroll, currentInsets);
        FrameLayout frame = new FrameLayout(activity);
        int screenWidth = activity.getResources().getConfiguration().screenWidthDp;
        // Large tablets use the extra width for more columns instead of leaving half the screen empty.
        boolean wideHome = homeActions != null && !isTelevision() && screenWidth >= 840;
        int maximumWidth = fullPage ? 960 : centered ? 550 : wideHome ? 1120 : 760;
        int gutter = screenWidth >= 800 ? 96 : fullPage ? 0 : centered ? 32 : 12;
        int width = dp(Math.min(maximumWidth, screenWidth - (roomRail == null ? gutter : Math.max(gutter, 86))));
        if (centered && !fullPage) {
            int panelInset = dp(screenWidth >= 720 ? 32 : 24);
            int verticalInset = dp(settingsLayout ? HomeVisual.PAGE_INSET : 32);
            content.setPadding(panelInset, verticalInset, panelInset, verticalInset);
            content.setBackground(shape(PAPER));
            frame.setPadding(0, dp(28), 0, dp(28));
        }
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(width, -2,
                centered ? Gravity.CENTER : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        if (landscape != 0 && homeActions != null) {
            int side = screenWidth < 600 ? dp(12) : content.getPaddingStart();
            content.setPaddingRelative(side, 0, side,
                    content.getPaddingBottom());
            placement.topMargin = dp(18);
            if (roomRail != null || screenWidth >= 800) {
                placement.gravity = Gravity.TOP | Gravity.START;
                placement.setMarginStart(dp(roomRail == null ? 40 : 64));
            }
        }
        if (content.getParent() instanceof android.view.ViewGroup previousFrame) {
            previousFrame.removeView(content);
        }
        if (homeActions == null) frame.addView(content, placement);
        else addDashboardContent(frame, placement);
        if (homeActions != null) {
            if (homeActions.getParent() instanceof android.view.ViewGroup previousFrame) {
                previousFrame.removeView(homeActions);
            }
            int margin = dp(screenWidth >= 800 ? 40 : 18);
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2,
                    Gravity.TOP | Gravity.END);
            corner.setMarginEnd(margin);
            corner.topMargin = dp(14);
            frame.addView(homeActions, corner);
        }
        if (roomRail != null) {
            if (roomRail.getParent() instanceof android.view.ViewGroup previousFrame) {
                previousFrame.removeView(roomRail);
            }
            var rail = new FrameLayout.LayoutParams(dp(42), dp(48), Gravity.TOP | Gravity.START);
            rail.setMarginStart(dp(12));
            rail.topMargin = dp(90);
            frame.addView(roomRail, rail);
        }
        scroll.addView(frame);
        if (homeActions != null) {
            dashboardScroll = scroll;
            scroll.setVerticalFadingEdgeEnabled(false);
            scroll.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) { }
                @Override public void onViewDetachedFromWindow(View view) {
                    if (dashboardScroll != view) return;
                    stopRoomAnimation();
                    roomProgress = 0f;
                    roomDrawer = null;
                    roomDismissArea = null;
                    dashboardRefresh = null;
                }
            });
        }
        if (landscape != 0) {
            scroll.setBackgroundColor(fullPage ? 0x4010151c : Color.TRANSPARENT);
            if (!centered) foregroundText(heading);
            if (screenWidth < 800 && homeActions == null) {
                placement.topMargin = dp(16);
            }
            showBackdrop(scroll, landscape);
            return;
        }
        if (!centered || fullPage && activity instanceof RingCallActivity) {
            activity.setContentView(scroll);
            return;
        }
        scroll.setBackgroundColor(Color.TRANSPARENT);
        showBackdrop(scroll, 0);
    }

    private void addDashboardContent(FrameLayout frame, FrameLayout.LayoutParams placement) {
        var dashboard = new LinearLayout(activity);
        dashboard.setOrientation(LinearLayout.VERTICAL);
        dashboard.setPadding(0, content.getPaddingTop(), 0, content.getPaddingBottom());
        var dashboardPlacement = new FrameLayout.LayoutParams(-1, -2);
        dashboardPlacement.topMargin = placement.topMargin;
        frame.addView(dashboard, dashboardPlacement);

        int start = content.getPaddingStart();
        int end = content.getPaddingEnd();
        // Keep the dashboard column between strips, and let each strip span the viewport.
        LinearLayout section = null;
        LinearLayout firstSection = null;
        var stripContents = new java.util.ArrayList<View>();
        while (content.getChildCount() > 0) {
            View child = content.getChildAt(0);
            var childPlacement = (LinearLayout.LayoutParams) child.getLayoutParams();
            content.removeViewAt(0);
            if (child instanceof HorizontalScrollView strip) {
                View inset = isTelevision() && strip instanceof PillStrip ? strip : strip.getChildAt(0);
                inset.setPaddingRelative(start, 0, end, 0);
                stripContents.add(inset);
                childPlacement.width = LinearLayout.LayoutParams.MATCH_PARENT;
                dashboard.addView(strip, childPlacement);
                section = null;
            } else {
                if (section == null) {
                    var sectionFrame = new FrameLayout(activity);
                    dashboard.addView(sectionFrame, new LinearLayout.LayoutParams(-1, -2));
                    section = new LinearLayout(activity);
                    section.setOrientation(LinearLayout.VERTICAL);
                    section.setPaddingRelative(start, 0, end, 0);
                    var sectionPlacement = new FrameLayout.LayoutParams(placement);
                    sectionPlacement.topMargin = 0;
                    sectionFrame.addView(section, sectionPlacement);
                    if (firstSection == null) firstSection = section;
                }
                section.addView(child, childPlacement);
            }
        }
        if (firstSection != null && !stripContents.isEmpty()) {
            firstSection.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                // The strips scroll edge to edge, but their first items align with the title.
                int columnStart = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                        ? dashboard.getWidth() - right : left;
                int stripStart = columnStart + start;
                for (var stripContent : stripContents) {
                    if (stripContent.getPaddingStart() != stripStart) {
                        stripContent.setPaddingRelative(stripStart, 0, end, 0);
                        // Changed during a layout pass: measure again, or the strip keeps its old width
                        // and its last pill is cut (seen on tablets when returning to Home).
                        stripContent.post(stripContent::requestLayout);
                    }
                }
            });
        }
    }

    /**
     * With the remote, ScrollView only scrolls far enough to show the focused button, so going
     * back up left the title and the top-corner buttons half hidden. When the focused view fits in
     * the first (or last) screenful, show the whole top (or bottom) instead.
     */
    private static final class EdgeScrollView extends ScrollView {
        private final android.graphics.Rect focusedArea = new android.graphics.Rect();

        EdgeScrollView(android.content.Context context) {
            super(context);
        }

        @Override public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            if (focused == null || isInTouchMode()) return;
            post(() -> revealEdge(focused));
        }

        private void revealEdge(View focused) {
            if (!focused.isAttachedToWindow() || !focused.hasFocus() || getChildCount() == 0) return;
            focused.getDrawingRect(focusedArea);
            try {
                offsetDescendantRectToMyCoords(focused, focusedArea);
            } catch (IllegalArgumentException notInside) {
                return;
            }
            int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
            int end = Math.max(0, getChildAt(0).getHeight() - viewport);
            // Room for the focus ring and the slight zoom of a focused tile.
            int margin = Math.round(24 * getResources().getDisplayMetrics().density);
            if (focusedArea.bottom + margin <= viewport) {
                if (getScrollY() != 0) smoothScrollTo(0, 0);
            } else if (focusedArea.top - margin >= end && getScrollY() != end) {
                smoothScrollTo(0, end);
            }
        }
    }

    private static void applySafeArea(View view, androidx.core.view.WindowInsetsCompat insets) {
        var safe = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                | androidx.core.view.WindowInsetsCompat.Type.ime());
        view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
    }

    private void showBackdrop(ScrollView scroll, int landscape) {
        FrameLayout existing = activity.findViewById(android.R.id.content);
        Object key = landscape == 0 ? SETUP_LAYERS : landscape;
        FrameLayout layers = existing.findViewWithTag(key);
        if (layers == null) {
            layers = new FrameLayout(activity);
            layers.setTag(key);
            int image = landscape == 0 ? R.drawable.nordic_house : landscape;
            var backdrop = new WinterBackdrop(activity, image, !isTelevision());
            layers.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
            layers.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
            activity.setContentView(layers);
        } else {
            layers.removeViews(1, layers.getChildCount() - 1);
            layers.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
            androidx.core.view.ViewCompat.requestApplyInsets(scroll);
        }
    }

    boolean replaceBackdrop(int previous, int image) {
        FrameLayout root = activity.findViewById(android.R.id.content);
        FrameLayout layers = root.findViewWithTag(previous);
        if (layers == null || !(layers.getChildAt(0) instanceof WinterBackdrop backdrop)) return false;
        backdrop.setImage(image);
        layers.setTag(image);
        return true;
    }

    /** A rounded card with a small heading, for rows of switches in settings. */
    LinearLayout settingsCard(int heading) {
        var visual = HomeVisual.cream(activity);
        var card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(visual.shape(visual.surface, HomeVisual.TILE_RADIUS, Color.TRANSPARENT));
        card.setPaddingRelative(dp(16), dp(12), dp(12), dp(6));
        if (heading != 0) {
            var title = new TextView(activity);
            title.setText(heading);
            title.setTextSize(14);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setTextColor(visual.muted);
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            card.addView(title);
        }
        add(content, card);
        return card;
    }

    /** One row with a title, a detail line and a switch. Returns the detail line to update later. */
    TextView switchRow(LinearLayout card, int label, boolean checked,
                       android.widget.CompoundButton.OnCheckedChangeListener listener) {
        return switchRow(card, activity.getText(label), checked, listener);
    }

    /** Same as {@link #switchRow(LinearLayout, int, boolean, android.widget.CompoundButton.OnCheckedChangeListener)} with a name from the server. */
    TextView switchRow(LinearLayout card, CharSequence label, boolean checked,
                       android.widget.CompoundButton.OnCheckedChangeListener listener) {
        var visual = HomeVisual.cream(activity);
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(settingsLayout ? HomeVisual.TOUCH_TARGET : 56));
        var text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        var title = new TextView(activity);
        title.setText(label);
        title.setTextSize(settingsLayout ? HomeVisual.SETTINGS_SP : 16);
        title.setTextColor(visual.ink);
        text.addView(title);
        var detail = new TextView(activity);
        detail.setTextSize(13);
        detail.setTextColor(visual.muted);
        detail.setVisibility(View.GONE);
        detail.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable value) {
                detail.setVisibility(value.length() == 0 ? View.GONE : View.VISIBLE);
            }
        });
        text.addView(detail);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        var theme = new ContextThemeWrapper(activity, com.google.android.material.R.style.Theme_Material3_Light_NoActionBar);
        var toggle = new com.google.android.material.materialswitch.MaterialSwitch(theme);
        toggle.setChecked(checked);
        toggle.setContentDescription(label);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{visual.onPrimary, visual.muted}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{visual.primary, visual.tonal}));
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle, new LinearLayout.LayoutParams(-2, dp(HomeVisual.TOUCH_TARGET)));
        row.setOnClickListener(view -> toggle.toggle());
        if (card.getChildCount() > 1) {
            var divider = new View(activity);
            divider.setBackgroundColor(visual.border);
            card.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return detail;
    }

    /** A card with an icon, a title, a detail line and a switch. {@code open} replaces the tap on the row when not null. */
    TextView switchCard(int image, int label, boolean checked, Runnable open,
                        android.widget.CompoundButton.OnCheckedChangeListener listener) {
        var card = settingsCard(0);
        card.setPaddingRelative(dp(16), dp(8), dp(12), dp(8));
        var detail = switchRow(card, label, checked, listener);
        var row = (LinearLayout) card.getChildAt(card.getChildCount() - 1);
        var icon = new android.widget.ImageView(activity);
        icon.setImageResource(image);
        icon.setColorFilter(HomeVisual.INK);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var place = new LinearLayout.LayoutParams(dp(24), dp(24));
        place.setMarginEnd(dp(14));
        row.addView(icon, 0, place);
        if (open != null) {
            row.setFocusable(true);
            row.setOnClickListener(view -> open.run());
        }
        return detail;
    }

    /**
     * One row with a title, a detail line and, at the end, a small pill button ({@code chip} not 0)
     * or a check mark ({@code checked}). Tapping the row does the same as the pill.
     */
    View infoRow(LinearLayout card, CharSequence label, CharSequence detailText, int chip, boolean checked,
                 View.OnClickListener listener) {
        var visual = HomeVisual.cream(activity);
        var row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(settingsLayout ? HomeVisual.TOUCH_TARGET : 56));
        row.setPadding(0, dp(6), 0, dp(6));
        var text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        var title = new TextView(activity);
        title.setText(label);
        title.setTextSize(settingsLayout ? HomeVisual.SETTINGS_SP : 16);
        title.setTextColor(visual.ink);
        text.addView(title);
        if (detailText != null && detailText.length() > 0) {
            var detail = new TextView(activity);
            detail.setText(detailText);
            detail.setTextSize(13);
            detail.setTextColor(visual.muted);
            text.addView(detail);
        }
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (chip != 0) {
            var pill = new Button(activity);
            pill.setText(chip);
            pill.setAllCaps(false);
            pill.setTextSize(14);
            pill.setTextColor(visual.ink);
            pill.setMinHeight(dp(HomeVisual.SECONDARY_PILL_HEIGHT));
            pill.setMinimumHeight(dp(HomeVisual.SECONDARY_PILL_HEIGHT));
            pill.setMinWidth(0);
            pill.setMinimumWidth(0);
            pill.setPadding(dp(14), 0, dp(14), 0);
            pill.setBackground(visual.shape(visual.tonal, HomeVisual.PILL_RADIUS, Color.TRANSPARENT));
            pill.setOnClickListener(listener);
            row.addView(pill, new LinearLayout.LayoutParams(-2, dp(HomeVisual.SECONDARY_PILL_HEIGHT)));
        } else if (checked) {
            var mark = new android.widget.ImageView(activity);
            mark.setImageResource(R.drawable.ic_check);
            mark.setColorFilter(HomeVisual.SUCCESS_TEXT);
            mark.setContentDescription(activity.getString(R.string.homes_active));
            row.addView(mark, new LinearLayout.LayoutParams(dp(24), dp(24)));
        }
        if (listener != null) {
            row.setFocusable(true);
            row.setOnClickListener(listener);
        }
        int count = card.getChildCount();
        if (count > 0 && "info_row".equals(card.getChildAt(count - 1).getTag())) {
            var divider = new View(activity);
            divider.setBackgroundColor(visual.border);
            card.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
        }
        row.setTag("info_row");
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void add(LinearLayout parent, View view) {
        parent.addView(view, sectionContentPlacement());
    }

    private LinearLayout.LayoutParams sectionContentPlacement() {
        var placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(HomeVisual.CONTROL_GAP);
        return placement;
    }

    private GradientDrawable shape(int color) {
        return shape(color, dp(HomeVisual.TILE_RADIUS));
    }

    private static GradientDrawable shape(int color, float radius) {
        return HomeVisual.shape(color, radius);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
