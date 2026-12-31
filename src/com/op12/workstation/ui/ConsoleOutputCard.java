package com.op12.workstation.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.op12.workstation.domain.PrivacyRedactor;
import com.op12.workstation.util.I18n;
import java.util.function.Consumer;

/** Collapsible monospace output console shared across Control, Services, and ServiceDetail views. */
final class ConsoleOutputCard extends LinearLayout {
    private final TextView txtTitle;
    private final TextView btnCopy;
    private final TextView btnHide;
    private final TextView txtBody;

    ConsoleOutputCard(Context ctx, int bottomMarginDp, Consumer<String> onCopy) {
        super(ctx);
        setOrientation(VERTICAL);
        setBackground(DesignSystem.box(ctx, DesignSystem.SURFACE, DesignSystem.HAIRLINE,
                DesignSystem.RADIUS_LG, DesignSystem.HAIRLINE_DP));
        int p = DesignSystem.dp(ctx, DesignSystem.cardPaddingDp(ctx));
        setPadding(p, p, p, p);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = DesignSystem.dp(ctx, bottomMarginDp);
        setLayoutParams(lp);
        setVisibility(GONE);

        LinearLayout hdr = DesignSystem.row(ctx);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        txtTitle = DesignSystem.tv(ctx, "",
                DesignSystem.TYPE_BODY, DesignSystem.LH_BODY, DesignSystem.ACCENT, true);
        hdr.addView(txtTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (onCopy != null) {
            btnCopy = DesignSystem.textAction(ctx, "", DesignSystem.ACCENT);
            hdr.addView(btnCopy);
        } else {
            btnCopy = null;
        }

        btnHide = DesignSystem.textAction(ctx, "", DesignSystem.TEXT_TERTIARY);
        btnHide.setOnClickListener(v -> setVisibility(GONE));
        hdr.addView(btnHide);
        addView(hdr);

        txtBody = DesignSystem.consoleBox(ctx);
        if (btnCopy != null) {
            btnCopy.setOnClickListener(v -> onCopy.accept(txtBody.getText().toString()));
        }
        addView(DesignSystem.withTop(ctx, txtBody, DesignSystem.SPACE_2));
        applyLanguage();
    }

    void applyCardPadding() {
        int p = DesignSystem.dp(getContext(), DesignSystem.cardPaddingDp(getContext()));
        setPadding(p, p, p, p);
    }

    void applyLanguage() {
        if (btnCopy != null) btnCopy.setText(I18n.t("复制", "Copy"));
        btnHide.setText(I18n.t("隐藏", "Hide"));
    }

    void showRunning(String prefix, String label, String bodyText) {
        setVisibility(VISIBLE);
        txtTitle.setText(PrivacyRedactor.redactText(prefix + (label == null ? "" : label)));
        txtTitle.setTextColor(DesignSystem.ACCENT);
        txtBody.setText(PrivacyRedactor.redactText(bodyText == null ? "" : bodyText));
    }

    void showOutput(String label, boolean ok, String output) {
        setVisibility(VISIBLE);
        String safeLabel = PrivacyRedactor.redactText(label == null ? "" : label);
        txtTitle.setText((ok ? I18n.t("完成: ", "OK: ") : I18n.t("失败: ", "ERR: ")) + safeLabel);
        txtTitle.setTextColor(ok ? DesignSystem.OK : DesignSystem.ERR);
        txtBody.setText(output == null || output.isEmpty()
                ? I18n.t("(无输出)", "(No output)")
                : PrivacyRedactor.redactText(output));
    }

    void clearAndHide() {
        txtTitle.setText("");
        txtBody.setText("");
        setVisibility(GONE);
    }
}
