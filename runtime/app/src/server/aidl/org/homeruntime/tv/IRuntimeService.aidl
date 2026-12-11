package org.homeruntime.tv;

interface IRuntimeService {
    String start(String activeLanAddress);
    String stop();
    boolean isReady();
    boolean isRunning();
    boolean isInstalling();
    String awaitStartup();
    int stage();
    int progressPercent();
    String restart(String activeLanAddress);
    String setLanAccess(boolean enabled, String activeLanAddress);
    String remove();
    int port();
    String setPort(int port, String activeLanAddress);
    String createCheckpoint(String activeLanAddress);
    boolean hasCoreUpdate();
    String stageCoreUpdate();
    String applyCoreUpdate(String activeLanAddress);
}
