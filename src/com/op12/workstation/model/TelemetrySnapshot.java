package com.op12.workstation.model;

import com.op12.workstation.domain.BootstrapPlan;
import java.util.Collections;
import java.util.List;

public final class TelemetrySnapshot {
    public final DeviceMetrics metrics;
    public final BootstrapPlan.StackMode reportedStack;
    public final long timestampMs;
    public final String transport;
    public final String serial;
    public final String model;
    public final String androidVersion;
    public final long uptimeSec;
    public final String usbFunction;
    public final boolean usbClean;
    public final String tailscaleIp;
    public final boolean tailscaleConnected;

    public final boolean sshdRunning;
    public final boolean syncthingRunning;
    public final boolean fileshareRunning;
    public final boolean autoRunning;
    public final boolean guardRunning;
    public final String syncthingId;

    public final String perfMode;
    public final String perfLock;
    public final List<String> activeLeases;
    public final boolean thermalThrottled;
    public final double p0MaxGhz;
    public final double p2MaxGhz;
    public final double p5MaxGhz;
    public final double p7MaxGhz;
    public final int gpuMinMhz;
    public final int gpuMaxMhz;
    public final int gpuCurMhz;
    public final String uclampMin;
    public final boolean latencySensitive;
    public final String waltBoost;

    public final double battTempC;
    public final double shellTempC;
    public final int batteryCap;
    public final String batteryStatus;

    public final String debianVersion;
    public final boolean debianMounted;
    public final boolean debianShmMounted;

    public final boolean virtualDisplayActive;
    public final boolean ffmpegActive;

    public final int ramTotalMb;
    public final int ramUsedMb;
    public final int swapTotalMb;
    public final int swapUsedMb;

    public final String ufsTotal;
    public final String ufsUsed;
    public final String ufsAvail;
    public final int ufsUsedPct;
    public final int obsidianFiles;
    public final int mediaInCount;
    public final int mediaOutCount;

    public TelemetrySnapshot(
            long timestampMs,
            String transport,
            String serial,
            String model,
            String androidVersion,
            long uptimeSec,
            String usbFunction,
            boolean usbClean,
            String tailscaleIp,
            boolean sshdRunning,
            boolean syncthingRunning,
            boolean fileshareRunning,
            boolean autoRunning,
            boolean guardRunning,
            String syncthingId,
            String perfMode,
            String perfLock,
            List<String> activeLeases,
            boolean thermalThrottled,
            double p0MaxGhz,
            double p2MaxGhz,
            double p5MaxGhz,
            double p7MaxGhz,
            int gpuMinMhz,
            int gpuMaxMhz,
            int gpuCurMhz,
            String uclampMin,
            boolean latencySensitive,
            String waltBoost,
            double battTempC,
            double shellTempC,
            int batteryCap,
            String batteryStatus,
            String debianVersion,
            boolean debianMounted,
            boolean debianShmMounted,
            boolean virtualDisplayActive,
            boolean ffmpegActive,
            int ramTotalMb,
            int ramUsedMb,
            int swapTotalMb,
            int swapUsedMb,
            String ufsTotal,
            String ufsUsed,
            String ufsAvail,
            int ufsUsedPct,
            int obsidianFiles,
            int mediaInCount,
            int mediaOutCount,
            DeviceMetrics metrics
    ) {
        this(
                timestampMs,
                transport,
                serial,
                model,
                androidVersion,
                uptimeSec,
                usbFunction,
                usbClean,
                tailscaleIp,
                tailscaleIp != null && !tailscaleIp.trim().isEmpty(),
                sshdRunning,
                syncthingRunning,
                fileshareRunning,
                autoRunning,
                guardRunning,
                syncthingId,
                perfMode,
                perfLock,
                activeLeases,
                thermalThrottled,
                p0MaxGhz,
                p2MaxGhz,
                p5MaxGhz,
                p7MaxGhz,
                gpuMinMhz,
                gpuMaxMhz,
                gpuCurMhz,
                uclampMin,
                latencySensitive,
                waltBoost,
                battTempC,
                shellTempC,
                batteryCap,
                batteryStatus,
                debianVersion,
                debianMounted,
                debianShmMounted,
                virtualDisplayActive,
                ffmpegActive,
                ramTotalMb,
                ramUsedMb,
                swapTotalMb,
                swapUsedMb,
                ufsTotal,
                ufsUsed,
                ufsAvail,
                ufsUsedPct,
                obsidianFiles,
                mediaInCount,
                mediaOutCount,
                metrics,
                BootstrapPlan.StackMode.NONE
        );
    }

    public TelemetrySnapshot(
            long timestampMs,
            String transport,
            String serial,
            String model,
            String androidVersion,
            long uptimeSec,
            String usbFunction,
            boolean usbClean,
            String tailscaleIp,
            boolean sshdRunning,
            boolean syncthingRunning,
            boolean fileshareRunning,
            boolean autoRunning,
            boolean guardRunning,
            String syncthingId,
            String perfMode,
            String perfLock,
            List<String> activeLeases,
            boolean thermalThrottled,
            double p0MaxGhz,
            double p2MaxGhz,
            double p5MaxGhz,
            double p7MaxGhz,
            int gpuMinMhz,
            int gpuMaxMhz,
            int gpuCurMhz,
            String uclampMin,
            boolean latencySensitive,
            String waltBoost,
            double battTempC,
            double shellTempC,
            int batteryCap,
            String batteryStatus,
            String debianVersion,
            boolean debianMounted,
            boolean debianShmMounted,
            boolean virtualDisplayActive,
            boolean ffmpegActive,
            int ramTotalMb,
            int ramUsedMb,
            int swapTotalMb,
            int swapUsedMb,
            String ufsTotal,
            String ufsUsed,
            String ufsAvail,
            int ufsUsedPct,
            int obsidianFiles,
            int mediaInCount,
            int mediaOutCount,
            DeviceMetrics metrics,
            BootstrapPlan.StackMode reportedStack
    ) {
        this(
                timestampMs, transport, serial, model, androidVersion, uptimeSec,
                usbFunction, usbClean, tailscaleIp, tailscaleIp != null && !tailscaleIp.trim().isEmpty(),
                sshdRunning, syncthingRunning, fileshareRunning, autoRunning, guardRunning,
                syncthingId, perfMode, perfLock, activeLeases, thermalThrottled,
                p0MaxGhz, p2MaxGhz, p5MaxGhz, p7MaxGhz, gpuMinMhz, gpuMaxMhz, gpuCurMhz,
                uclampMin, latencySensitive, waltBoost, battTempC, shellTempC, batteryCap, batteryStatus,
                debianVersion, debianMounted, debianShmMounted, virtualDisplayActive, ffmpegActive,
                ramTotalMb, ramUsedMb, swapTotalMb, swapUsedMb, ufsTotal, ufsUsed, ufsAvail, ufsUsedPct,
                obsidianFiles, mediaInCount, mediaOutCount, metrics, reportedStack
        );
    }

    public TelemetrySnapshot(
            long timestampMs,
            String transport,
            String serial,
            String model,
            String androidVersion,
            long uptimeSec,
            String usbFunction,
            boolean usbClean,
            String tailscaleIp,
            boolean tailscaleConnected,
            boolean sshdRunning,
            boolean syncthingRunning,
            boolean fileshareRunning,
            boolean autoRunning,
            boolean guardRunning,
            String syncthingId,
            String perfMode,
            String perfLock,
            List<String> activeLeases,
            boolean thermalThrottled,
            double p0MaxGhz,
            double p2MaxGhz,
            double p5MaxGhz,
            double p7MaxGhz,
            int gpuMinMhz,
            int gpuMaxMhz,
            int gpuCurMhz,
            String uclampMin,
            boolean latencySensitive,
            String waltBoost,
            double battTempC,
            double shellTempC,
            int batteryCap,
            String batteryStatus,
            String debianVersion,
            boolean debianMounted,
            boolean debianShmMounted,
            boolean virtualDisplayActive,
            boolean ffmpegActive,
            int ramTotalMb,
            int ramUsedMb,
            int swapTotalMb,
            int swapUsedMb,
            String ufsTotal,
            String ufsUsed,
            String ufsAvail,
            int ufsUsedPct,
            int obsidianFiles,
            int mediaInCount,
            int mediaOutCount,
            DeviceMetrics metrics,
            BootstrapPlan.StackMode reportedStack
    ) {
        this.metrics = metrics;
        this.reportedStack = reportedStack == null ? BootstrapPlan.StackMode.NONE : reportedStack;
        this.timestampMs = timestampMs;
        this.transport = nonNull(transport, "unknown");
        // Never retain raw device serial or OEM hardware model in snapshot memory.
        this.serial = "";
        this.model = "EdgeNode";
        this.androidVersion = nonNull(androidVersion, "");
        this.uptimeSec = Math.max(0L, uptimeSec);
        this.usbFunction = nonNull(usbFunction, "");
        this.usbClean = usbClean;
        this.tailscaleIp = nonNull(tailscaleIp, "");
        this.tailscaleConnected = tailscaleConnected || !this.tailscaleIp.isEmpty();
        this.sshdRunning = sshdRunning;
        this.syncthingRunning = syncthingRunning;
        this.fileshareRunning = fileshareRunning;
        this.autoRunning = autoRunning;
        this.guardRunning = guardRunning;
        this.syncthingId = nonNull(syncthingId, "");
        this.perfMode = nonNull(perfMode, "daily");
        this.perfLock = nonNull(perfLock, "");
        this.activeLeases = activeLeases == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(activeLeases);
        this.thermalThrottled = thermalThrottled;
        this.p0MaxGhz = p0MaxGhz;
        this.p2MaxGhz = p2MaxGhz;
        this.p5MaxGhz = p5MaxGhz;
        this.p7MaxGhz = p7MaxGhz;
        this.gpuMinMhz = gpuMinMhz;
        this.gpuMaxMhz = gpuMaxMhz;
        this.gpuCurMhz = gpuCurMhz;
        this.uclampMin = nonNull(uclampMin, "0.00");
        this.latencySensitive = latencySensitive;
        this.waltBoost = nonNull(waltBoost, "0");
        this.battTempC = battTempC;
        this.shellTempC = shellTempC;
        this.batteryCap = batteryCap;
        this.batteryStatus = nonNull(batteryStatus, "Unknown");
        this.debianVersion = nonNull(debianVersion, "not installed");
        this.debianMounted = debianMounted;
        this.debianShmMounted = debianShmMounted;
        this.virtualDisplayActive = virtualDisplayActive;
        this.ffmpegActive = ffmpegActive;
        this.ramTotalMb = ramTotalMb;
        this.ramUsedMb = ramUsedMb;
        this.swapTotalMb = swapTotalMb;
        this.swapUsedMb = swapUsedMb;
        this.ufsTotal = nonNull(ufsTotal, "-");
        this.ufsUsed = nonNull(ufsUsed, "-");
        this.ufsAvail = nonNull(ufsAvail, "-");
        this.ufsUsedPct = Math.max(0, Math.min(100, ufsUsedPct));
        this.obsidianFiles = Math.max(0, obsidianFiles);
        this.mediaInCount = Math.max(0, mediaInCount);
        this.mediaOutCount = Math.max(0, mediaOutCount);
    }

    private static String nonNull(String value, String fallback) {
        return value == null ? fallback : value;
    }

    public int ramUsedPct() {
        if (ramTotalMb <= 0) {
            return 0;
        }
        return (int) Math.round((ramUsedMb * 100.0) / ramTotalMb);
    }

    public boolean isNotCharging() {
        return "Not charging".equalsIgnoreCase(batteryStatus);
    }

    public boolean isDesktopActive() {
        return virtualDisplayActive || activeLeases.contains("desktop");
    }
}
