package com.catch7ng.ostatus;
oneway interface IAppearanceCallback {
    void onColourChanged(boolean black);
    void onColourUnavailable();
    void onMonitorStopped();
}
