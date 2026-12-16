package app.tally.expenses;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Locale;

/**
 * Optional on-device parser for transaction notifications from banking apps.
 * Android grants this broad special access only after the user explicitly enables Tally.
 * Original notification text is parsed in memory and is never persisted or exposed to JavaScript.
 */
public final class BankNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getPackageName() == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT)) != 0) return;
        Bundle extras = n.extras;
        if (extras == null) return;

        StringBuilder content = new StringBuilder();
        append(content, string(extras.getCharSequence(Notification.EXTRA_TITLE)));
        append(content, string(extras.getCharSequence(Notification.EXTRA_TEXT)));
        append(content, string(extras.getCharSequence(Notification.EXTRA_BIG_TEXT)));
        append(content, string(extras.getCharSequence(Notification.EXTRA_SUB_TEXT)));
        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null) for (CharSequence line : lines) append(content, string(line));
        if (content.length() == 0) return;

        BankSmsParser.Parsed parsed = BankSmsParser.parse(content.toString());
        if (parsed == null) return;

        String source = applicationLabel(sbn.getPackageName());
        if (source.isEmpty()) source = sbn.getPackageName();
        String lower = source.toLowerCase(Locale.ROOT);
        if (!lower.contains("بانک") && !lower.contains("bank")) source = "اعلان " + source;
        long when = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        // Raw content is used only as a one-way deduplication fingerprint inside saveDraft().
        BankSmsParser.saveDraft(this, parsed, source, when,
                "notification|" + sbn.getPackageName() + "|" + content);
    }

    private String applicationLabel(String packageName) {
        try {
            CharSequence label = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(packageName, 0));
            return label == null ? "" : label.toString();
        } catch (Exception ignored) { return ""; }
    }

    private static String string(CharSequence value) { return value == null ? "" : value.toString().trim(); }

    private static void append(StringBuilder out, String value) {
        if (value == null || value.trim().isEmpty()) return;
        if (out.length() > 0) out.append('\n');
        out.append(value.trim());
    }
}
