package com.op12.workstation;

import com.op12.workstation.data.TelemetryParser;
import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.List;

public final class ServiceCatalogMapperTest {
    private static final String BASELINE = String.join("\n",
            "SERIAL=TEST0001",
            "MODEL=PJD110",
            "ANDROID=16",
            "TS_IP=100.64.0.10",
            "D_SSHD=11514",
            "D_SYNCTHING=8752",
            "D_FILESHARE=",
            "D_AUTO=686",
            "D_GUARD=588",
            "ST_ID=EXAMPLE-TEST",
            "PERF_MODE=daily",
            "THROTTLED=0",
            "BATT_CAP=77",
            "BATT_STAT=Not charging",
            "SHELL_TEMP=31200",
            "BATT_TEMP=301",
            "DEB_VER=13.3",
            "DEB_MOUNTED=1",
            "DEB_SHM=1",
            "VDISP_ACTIVE=0",
            "FFMPEG_ACTIVE=0",
            "OBS_FILES=359",
            "MEDIA_IN=0",
            "MEDIA_OUT=0"
    );

    public static void registerAll() {
        TestRunner.run("ServiceCatalogMapper maps all 10 ported services into 3 professional groups", () -> {
            I18n.set(I18n.Lang.ZH);
            TelemetrySnapshot s = TelemetryParser.parse(BASELINE, "loopback", 1000L);
            List<ServiceItem> items = ServiceCatalogMapper.map(s);
            TestRunner.assertEquals(10, items.size(), "serviceCount");
            long runtime = items.stream().filter(i -> i.group == ServiceItem.Group.RUNTIME).count();
            long pipeline = items.stream().filter(i -> i.group == ServiceItem.Group.PIPELINE).count();
            long governance = items.stream().filter(i -> i.group == ServiceItem.Group.GOVERNANCE).count();
            TestRunner.assertEquals(3L, runtime, "runtimeGroup");
            TestRunner.assertEquals(4L, pipeline, "pipelineGroup");
            TestRunner.assertEquals(3L, governance, "governanceGroup");
            TestRunner.assertEquals(6, ServiceCatalogMapper.countOnline(s), "onlineCount");
        });

        TestRunner.run("ServiceCatalogMapper reflects active scrcpy, ffmpeg, thermal alert, and bilingual names", () -> {
            String activeRaw = BASELINE
                    .replace("VDISP_ACTIVE=0", "VDISP_ACTIVE=1")
                    .replace("FFMPEG_ACTIVE=0", "FFMPEG_ACTIVE=1")
                    .replace("THROTTLED=0", "THROTTLED=1")
                    .replace("D_FILESHARE=", "D_FILESHARE=9001");
            TelemetrySnapshot s = TelemetryParser.parse(activeRaw, "loopback", 2000L);

            I18n.set(I18n.Lang.EN);
            List<ServiceItem> items = ServiceCatalogMapper.map(s);
            ServiceItem desktop = findById(items, "scrcpy");
            ServiceItem media = findById(items, "mediacodec");
            ServiceItem guard = findById(items, "guard");
            ServiceItem fs = findById(items, "fileshare");

            TestRunner.assertEquals(ServiceItem.State.ACTIVE, desktop.state, "desktopActive");
            TestRunner.assertEquals(ServiceItem.State.ACTIVE, media.state, "mediaActive");
            TestRunner.assertEquals(ServiceItem.State.ALERT, guard.state, "guardAlert");
            TestRunner.assertEquals("svc:fileshare-stop", fs.actionKey, "fileshareStopAction");
            TestRunner.assertEquals("Tailscale File Gateway", fs.name, "englishServiceName");
            TestRunner.assertEquals("CORE RUNTIME", ServiceItem.Group.RUNTIME.title(), "englishGroupTitle");
            I18n.set(I18n.Lang.ZH);
        });

        TestRunner.run("ServiceCatalogMapper marks offline daemons STOPPED with start recovery action", () -> {
            String downRaw = BASELINE.replace("D_SSHD=11514", "D_SSHD=");
            TelemetrySnapshot s = TelemetryParser.parse(downRaw, "loopback", 3000L);
            ServiceItem sshd = findById(ServiceCatalogMapper.map(s), "sshd");
            TestRunner.assertEquals(ServiceItem.State.STOPPED, sshd.state, "sshdStopped");
            TestRunner.assertEquals("svc:sshd-start", sshd.actionKey, "sshdStartAction");
        });
    }

    private static ServiceItem findById(List<ServiceItem> items, String id) {
        return items.stream()
                .filter(i -> id.equals(i.id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing service id: " + id));
    }
}
