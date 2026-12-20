package org.homeruntime.tv;

enum SettingsGroup {
    DASHBOARD(R.string.settings_dashboard),
    DEVICES(R.string.settings_devices),
    ALERTS(R.string.settings_alerts),
    PERMISSIONS(R.string.settings_permissions),
    SERVER(R.string.settings_server),
    HELP(R.string.settings_help);

    final int title;

    SettingsGroup(int title) {
        this.title = title;
    }

    boolean visible(boolean tv) {
        return this != ALERTS && this != PERMISSIONS || !tv;
    }
}
