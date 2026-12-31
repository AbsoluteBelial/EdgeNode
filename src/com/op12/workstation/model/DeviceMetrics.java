package com.op12.workstation.model;

import java.util.Map;

/** Optional protocol v2 measurements. Negative values mean unavailable, never zero load. */
public final class DeviceMetrics {
    public final boolean v2, vaultReady, servicesFresh, storageFresh, usbFresh, chargingPaused;
    public final String shellSensor;
    public final double p0Ghz, p2Ghz, p5Ghz, p7Ghz, socC, volts, psiMemory, zramGiB, zramRatio;
    public final int gpuBusy, conflicts, serviceAge, storageAge;
    public final WatchdogStatus watchdog;
    public final TranscodeSummary transcode;
    public final DebianStatus debian;
    public final DebianTaskSummary debianTasks;
    public final EnduranceSummary endurance;

    public DeviceMetrics(Map<String, String> fields) {
        v2 = "2".equals(fields.get("SCHEMA"));
        serviceAge = (int) number(fields, "AGE_services");
        storageAge = (int) number(fields, "AGE_storage");
        int usbAge = (int) number(fields, "AGE_usb");
        servicesFresh = !v2 || (serviceAge >= 0 && serviceAge <= 15);
        storageFresh = !v2 || (storageAge >= 0 && storageAge <= 120);
        usbFresh = !v2 || (usbAge >= 0 && usbAge <= 60);
        vaultReady = storageFresh && ("1".equals(fields.get("VAULT_READY"))
                || (!fields.containsKey("VAULT_READY") && !v2 && number(fields, "OBS_FILES") > 0));
        conflicts = (int) number(fields, "OBS_CONFLICTS");
        chargingPaused = "0".equals(fields.get("CHARGE_ENABLE")) && "1".equals(fields.get("USB_ONLINE"))
                && "Not charging".equalsIgnoreCase(fields.get("BATT_STAT"));
        shellSensor = fields.getOrDefault("SHELL_SENSOR", "");
        p0Ghz = number(fields, "P0_CUR") / 1e6;
        p2Ghz = number(fields, "P2_CUR") / 1e6;
        p5Ghz = number(fields, "P5_CUR") / 1e6;
        p7Ghz = number(fields, "P7_CUR") / 1e6;
        gpuBusy = (int) number(fields, "GPU_BUSY");
        volts = number(fields, "VOLTAGE_UV") / 1e6;
        socC = number(fields, "SOC_TEMP") / 1e3;
        psiMemory = number(fields, "PSI_MEM");
        double physical = number(fields, "ZRAM_RAM");
        zramGiB = physical / (1024.0 * 1024 * 1024);
        zramRatio = physical > 0 ? number(fields, "ZRAM_RAW") / physical : -1;
        long upSec = (long) Math.max(0.0, number(fields, "UPTIME"));
        watchdog = WatchdogStatus.parse(fields, upSec);
        transcode = TranscodeSummary.parse(fields);
        debian = DebianStatus.parse(fields);
        debianTasks = DebianTaskSummary.parse(fields);
        endurance = EnduranceSummary.parse(fields);
    }

    private static double number(Map<String, String> fields, String key) {
        String raw = fields.get(key);
        if (raw == null || raw.isEmpty()) return -1;
        try {
            double d = Double.parseDouble(raw.replace("%", "").trim());
            return Double.isFinite(d) && d >= 0 ? d : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
