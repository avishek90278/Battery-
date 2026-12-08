package com.example.shizuku;

interface IHardwareBridge {
    void destroy() = 16777114;
    int getUid() = 1;
    String runThermalDump() = 2;
    String runTopProcesses() = 3;
    String runPowerDump() = 4;
    String runBatteryStatsSummary() = 5;
    String runBatteryDump() = 6;
    String runTelephonyDump() = 7;
    boolean forceStopPackage(String packageName) = 8;
    boolean setBackgroundRestriction(String packageName, boolean ignore) = 9;
    boolean setLowPowerMode(boolean enabled) = 10;
    boolean forceDeviceIdle(boolean enableIdle) = 11;
}
