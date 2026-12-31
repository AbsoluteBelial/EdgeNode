package com.op12.workstation;

import com.op12.workstation.domain.ServiceCatalogMapper;
import com.op12.workstation.model.ServiceItem;
import com.op12.workstation.model.TelemetrySnapshot;
import java.util.List;

final class TestFixtures {
    static final String OP12_HEADER = String.join("\n",
            "STACK=LEGACY_OP12",
            "SCHEMA=2",
            "MODEL=PJD110",
            "ANDROID=16",
            "PERF_MODE=daily",
            "BATT_CAP=80",
            "AGE_services=2"
    );

    static final String OP12_DAEMONS_HEALTHY = String.join("\n",
            "D_SSHD=11514",
            "D_SYNCTHING=8752",
            "D_AUTO=686",
            "D_GUARD=588",
            "SSH_READY=1",
            "SYNC_READY=1",
            "VAULT_READY=1",
            "AGE_storage=10",
            "AGE_usb=4",
            "THROTTLED=0",
            "BATT_TEMP=310",
            "SHELL_TEMP=32500",
            "BATT_STAT=Not charging"
    );

    private TestFixtures() {}

    static String join(String... parts) {
        return String.join("\n", parts);
    }

    static ServiceItem findService(List<ServiceItem> items, String id) {
        return items.stream()
                .filter(i -> id.equals(i.id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing service id: " + id));
    }

    static ServiceItem findService(TelemetrySnapshot snapshot, String id) {
        return findService(ServiceCatalogMapper.map(snapshot), id);
    }
}
