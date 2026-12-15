package app.tally.expenses;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional, on-device bank notification parser. It stores only a draft's amount, direction, date and app label;
 * notification bodies, account numbers, balances and verification codes are never persisted.
 */
public final class BankNotificationListener extends NotificationListenerService {
    private static final String PREFS = "tally_bank_drafts";
    private static final String KEY = "pending";
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\d])([\\d٠-٩۰-۹]{1,3}(?:[,٬، ]+[\\d٠-٩۰-۹]{3})+|[\\d٠-٩۰-۹]{4,})(?:[٫.][\\d٠-٩۰-۹]{1,2})?(?![\\d])");

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        Bundle e = n.extras;
        CharSequence title = e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body = e.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (body == null) body = e.getCharSequence(Notification.EXTRA_TEXT);
        String text = ((title == null ? "" : title.toString()) + " " + (body == null ? "" : body.toString())).trim();
        Parsed parsed = parse(text);
        if (parsed == null) return;
        String app = sbn.getPackageName();
        try {
            CharSequence label = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0));
            if (label != null) app = label.toString();
        } catch (Exception ignored) { }
        long when = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        String id = digest(sbn.getPackageName() + "|" + parsed.type + "|" + parsed.amount + "|" + normalize(text));
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(when));
        synchronized (BankNotificationListener.class) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            JSONArray old;
            try { old = new JSONArray(prefs.getString(KEY, "[]")); } catch (JSONException ex) { old = new JSONArray(); }
            for (int i = 0; i < old.length(); i++) {
                JSONObject item = old.optJSONObject(i);
                if (item != null && id.equals(item.optString("id"))) return;
            }
            JSONArray next = new JSONArray();
            try {
                JSONObject draft = new JSONObject().put("id", id).put("type", parsed.type)
                        .put("amount", parsed.amount).put("date", day).put("source", app).put("when", when);
                next.put(draft);
                for (int i = 0; i < old.length() && next.length() < 50; i++) {
                    JSONObject item = old.optJSONObject(i);
                    if (item != null) next.put(item);
                }
                prefs.edit().putString(KEY, next.toString()).apply();
            } catch (JSONException ignored) { }
        }
    }

    static final class Parsed {
        final String type; final long amount;
        Parsed(String type, long amount) { this.type = type; this.amount = amount; }
    }

    static Parsed parse(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String s = normalize(raw).toLowerCase(Locale.ROOT);
        // Never turn one-time passwords, authentication codes or card security messages into transactions.
        if (s.matches("(?s).*(otp|رمز|کد\u200c?تایید|کد\u200c?تأیید|verification|one.time.password|cvv).*")) return null;
        boolean income = s.matches("(?s).*(واریز|دریافت وجه|افزایش موجودی|credited|deposit(ed)?|received).*");
        boolean expense = s.matches("(?s).*(برداشت|خرید|پرداخت|کسر|debit(ed)?|withdraw(al)?|purchase|paid).*");
        if (income == expense) return null;
        Matcher m = AMOUNT.matcher(s);
        long amount = -1;
        while (m.find()) {
            String digits = m.group(1).replaceAll("[,٬، ]", "");
            try {
                long n = Long.parseLong(digits);
                if (n > 0) { amount = n; break; }
            } catch (NumberFormatException ignored) { }
        }
        if (amount <= 0) return null;
        return new Parsed(income ? "income" : "expense", amount);
    }

    private static String normalize(String s) {
        return s.replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4')
                .replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9')
                .replace('٠','0').replace('١','1').replace('٢','2').replace('٣','3').replace('٤','4')
                .replace('٥','5').replace('٦','6').replace('٧','7').replace('٨','8').replace('٩','9')
                .replace('ي','ی').replace('ك','ک').replace('\u200f',' ').replace('\u200e',' ').trim();
    }

    private static String digest(String s) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 12; i++) out.append(String.format(Locale.US, "%02x", bytes[i]));
            return out.toString();
        } catch (Exception e) { return Long.toHexString(s.hashCode()); }
    }
}
