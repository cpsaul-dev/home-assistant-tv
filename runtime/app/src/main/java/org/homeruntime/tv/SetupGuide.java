package org.homeruntime.tv;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;

final class SetupGuide {
    private SetupGuide() {}

    static void confirm(ComponentActivity activity, boolean install, Runnable back, Runnable accepted) {
        NordicPanel panel = new NordicPanel(activity, R.string.setup_guide_title, true);
        panel.description(R.string.setup_guide_needs, install ? R.string.setup_install_needs : R.string.setup_pair_needs);
        panel.description(install ? R.string.setup_guide_installs : R.string.settings_server, install ? R.string.setup_install_software : R.string.setup_pair_software);
        panel.description(R.string.setup_guide_data, install ? R.string.setup_install_data : R.string.setup_pair_data);

        OnBackPressedCallback backAction = new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                remove();
                back.run();
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, backAction);
        var confirm = panel.action(R.string.setup_guide_accept, view -> {
            backAction.remove();
            accepted.run();
        });
        panel.action(R.string.setup_guide_back, view -> backAction.handleOnBackPressed());
        panel.show();
        confirm.requestFocus();
    }
}
