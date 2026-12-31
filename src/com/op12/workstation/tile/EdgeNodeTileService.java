package com.op12.workstation.tile;

import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import com.op12.workstation.data.TelemetryRepository;
import com.op12.workstation.model.TelemetrySnapshot;
import com.op12.workstation.util.I18n;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class EdgeNodeTileService extends TileService {
    private final TelemetryRepository repository = new TelemetryRepository();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTileState();
    }

    @Override
    public void onClick() {
        super.onClick();
        executor.execute(() -> {
            if (!android.os.Process.myUserHandle().equals(android.os.UserHandle.getUserHandleForUid(0))) return;
            if (!repository.probePrivilegeMode().hasRoot()) return;
            com.op12.workstation.data.ProvisioningEngine engine =
                    new com.op12.workstation.data.ProvisioningEngine(this, repository);
            com.op12.workstation.data.RuntimeLocator.setDetected(engine.detectInstalledStack(repository.getPrivilegeMode()));
            try {
                TelemetrySnapshot actual = repository.fetchSnapshot();
                String target = "workstation".equalsIgnoreCase(actual.perfMode) ? "perf:daily" : "perf:workstation";
                if (!repository.executeAllowedAction(target).ok) {
                    applyTile(Tile.STATE_UNAVAILABLE, I18n.t("切换失败", "Switch failed"));
                    return;
                }
            } catch (java.io.IOException ex) {
                applyTile(Tile.STATE_UNAVAILABLE, I18n.t("遥测离线", "Offline"));
                return;
            }
            if (!executor.isShutdown()) syncTileState();
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void syncTileState() {
        executor.execute(() -> {
            try {
                TelemetrySnapshot snap = repository.fetchSnapshot();
                boolean isWs = "workstation".equalsIgnoreCase(snap.perfMode);
                String sub = String.format(Locale.US, "%s · %.1f°C",
                        I18n.perfMode(snap.perfMode), snap.shellTempC);
                applyTile(isWs ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE, sub);
            } catch (Exception ex) {
                applyTile(Tile.STATE_UNAVAILABLE, I18n.t("遥测离线", "Offline"));
            }
        });
    }

    private void applyTile(int state, String subtitle) {
        mainHandler.post(() -> {
            Tile tile = getQsTile();
            if (tile == null) return;
            tile.setState(state);
            tile.setLabel("EdgeNode");
            tile.setSubtitle(subtitle);
            tile.updateTile();
        });
    }
}
