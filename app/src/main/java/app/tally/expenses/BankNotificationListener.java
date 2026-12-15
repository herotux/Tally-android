package app.tally.expenses;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.os.Bundle;

/**
 * Optional fallback for banking apps that publish transaction notifications instead of SMS.
 * The shared parser stores only a local draft; it never persists the notification body.
 */
public final class BankNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        Bundle e = n.extras;
        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body = e.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (body == null) body = e.getCharSequence(Notification.EXTRA_TEXT);
        String text = ((title == null ? "" : title.toString()) + "\n" +
                (body == null ? "" : body.toString())).trim();
        BankSmsParser.Parsed parsed = BankSmsParser.parse(text);
        if (parsed == null) return;
        String app = sbn.getPackageName();
        try {
            CharSequence label = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(app, 0));
            if (label != null) app = label.toString();
        } catch (Exception ignored) { }
        long when = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        BankSmsParser.saveDraft(this, parsed, app, when, "notification|" + sbn.getPackageName() + "|" + text);
    }
}
