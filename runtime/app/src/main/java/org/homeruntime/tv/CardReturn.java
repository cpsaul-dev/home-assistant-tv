package org.homeruntime.tv;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import java.lang.ref.WeakReference;

/** Device dialogs share one entry and return path, including system Back and outside taps. */
final class CardReturn extends Dialog {
    private final HomeActivity home;
    private final String entity;
    private CardMotion motion;

    CardReturn(HomeActivity home, Context context, String entity, boolean page) {
        super(context, page ? R.style.HomeDevicePage : 0);
        this.home = home;
        this.entity = entity;
        getWindow().setWindowAnimations(0);
    }

    CardReturn(HomeActivity home, String entity) {
        this(home, home, entity, false);
    }

    @Override public void show() {
        if (!isShowing()) {
            motion = CardMotion.open(getWindow(), home.getWindow().getDecorView(), entity);
        }
        super.show();
    }

    @Override public void dismiss() {
        if (motion != null && isShowing() && !home.isFinishing() && !home.isDestroyed()
                && motion.close(this::finishDismiss)) return;
        finishDismiss();
    }

    private void finishDismiss() {
        if (motion != null) motion.dispose();
        motion = null;
        super.dismiss();
    }

    private static WeakReference<View> launching = new WeakReference<>(null);

    static void launchIntercom(HomeActivity home, android.content.Intent intent) {
        launching = new WeakReference<>(home.getWindow().getDecorView());
        home.startActivity(intent,android.app.ActivityOptions.makeCustomAnimation(home,0,0).toBundle());
    }

    static View takeDashboard() {
        View previous = launching.get();
        launching.clear();
        return previous;
    }
}
