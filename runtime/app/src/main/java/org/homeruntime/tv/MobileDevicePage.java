package org.homeruntime.tv;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

final class MobileDevicePage {
    private MobileDevicePage() {}

    static Dialog dialog(Context host) {
        return new Dialog(host, R.style.HomeDevicePage);
    }

    static void addFooter(LinearLayout page, View back, HomeVisual visual) {
        int inset = HomeVisual.dp(page.getContext(), HomeVisual.PAGE_INSET);
        var divider = new View(page.getContext());
        divider.setBackgroundColor(visual.border);
        page.addView(divider, new LinearLayout.LayoutParams(-1, HomeVisual.dp(page.getContext(), 1)));
        var footer = new LinearLayout.LayoutParams(-1, -2);
        footer.setMargins(inset, 0, inset, 0);
        page.addView(back, footer);
    }

    static void show(Dialog dialog, LinearLayout page, HomeVisual visual) {
        var window = dialog.getWindow();
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(visual.surface));
        page.setBackgroundColor(visual.surface);
        WindowCompat.setDecorFitsSystemWindows(window, false);
        ViewCompat.setOnApplyWindowInsetsListener(page, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        var bars = WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(true);
        bars.setAppearanceLightNavigationBars(true);
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        dialog.show();
    }
}
