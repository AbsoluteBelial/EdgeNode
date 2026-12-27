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
    private volatile boolean workstationActive = false;

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTileState();
    }

    @Override
    public void onClick() {
        super.onClick();
        final String action = workstationActive ? "perf:daily" : "perf:workstation";
        executor.execute(() -> {
            repository.executeAllowedAction(action);
            syncTileState();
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
                workstationActive = isWs;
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
