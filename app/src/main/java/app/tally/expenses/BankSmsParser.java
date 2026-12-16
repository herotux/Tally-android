package app.tally.expenses;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conservative, offline parser for newly received Iranian bank SMS.
 * Amounts are normalized to Rial. Messages without an explicit unit default to Rial;
 * conflicting units, OTP/security content, or unclear transaction direction are rejected.
 */
final class BankSmsParser {
    private static final Pattern AMOUNT_AFTER_KEYWORD = Pattern.compile(
            "(?:مبلغ|برداشت|واریز|خرید|پرداخت|کسر|دریافت|بدهکار|بستانکار|انتقال|deposit|withdrawal|purchase|debit|credit)"
            + "[^\\d\\n]{0,45}([+-]?\\s*(?:\\d{1,3}(?:[,٬، ]+\\d{3})+|\\d{4,}))"
            + "\\s*([+-])?\\s*(ریال|تومان|rials?|irr|tomans?|irt)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_WITH_UNIT = Pattern.compile(
            "([+-]?\\s*(?:\\d{1,3}(?:[,٬، ]+\\d{3})+|\\d{4,}))\\s*([+-])?\\s*(ریال|تومان|rials?|irr|tomans?|irt)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLUE_AMOUNT = Pattern.compile("([+-]?\\s*(?:\\d{1,3}(?:[,٬، ]+\\d{3})+|\\d{4,}))\\s*([+-])?\\s*(ریال|تومان|rials?|irr|tomans?|irt)?[^\\n]{0,40}(?:به\\s*حساب(?:\\s*شما)?\\s*نشست|از\\s*حساب(?:\\s*شما)?\\s*پرید)", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTP = Pattern.compile(
            "(otp|رمز\\s*پویا|رمز\\s*یکبار\\s*مصرف|رمز\\s*ورود|کد\\s*تایید|کد\\s*تأیید|کد\\s*امنیتی|cvv|verification|one.time.password)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT = Pattern.compile("(?:شماره\\s*)?حساب\\s*[:：]?\\s*([0-9]{8,20})", Pattern.CASE_INSENSITIVE);
    private static final Pattern BANK = Pattern.compile(
            "(?:(?:بانک|bank)\\s*)?(ملی|ملت|صادرات|تجارت|سپه|رفاه|کشاورزی|مسکن|پست\\s*بانک|توسعه\\s*تعاون|توسعه\\s*صادرات|اقتصاد\\s*نوین|پارسیان|پاسارگاد|سامان|شهر|دی|سرمایه|کارآفرین|سینا|حکمت(?:\\s*ایرانیان)?|انصار|آینده|خاورمیانه|ایران\\s*زمین|گردشگری|رسالت|مهر\\s*ایران|مهر\\s*اقتصاد|قوامین|نور|کوثر|ملل|صنعت\\s*و\\s*معدن|توسعه|ونزوئلا|بلو(?:\\s*بانک)?|ویپاد|بانکینو|Melli|Mellat|Saderat|Tejarat|Sepah|Refah|Keshavarzi|Maskan|Post\\s*Bank|Tosee\\s*Taavon|Tosee\\s*Saderat|Eghtesad\\s*Novin|Parsian|Pasargad|Saman|Shahr|Dey|Sarmayeh|Karafarin|Sina|Hekmat|Ansar|Middle\\s*East|Iran\\s*Zamin|Gardeshgari|Resalat|Mehr(?:\\s*Iran)?|Ghavamin|Noor|Kosar|Melal|Sanat\\s*Madan|Iran\\s*Venezuela|Blu|Wepod|Bankino|Mofid|EDBI)",
            Pattern.CASE_INSENSITIVE);

    static final class Parsed {
        final String type;
        final long amountRial;
        final String bank;
        final String bankKey;
        final String bankAccountLast4;
        Parsed(String type, long amountRial, String bank, String bankKey, String bankAccountLast4) {
            this.type = type;
            this.amountRial = amountRial;
            this.bank = bank;
            this.bankKey = bankKey;
            this.bankAccountLast4 = bankAccountLast4;
        }
    }

    private BankSmsParser() { }

    static Parsed parse(String raw) {
        return parse(raw, false);
    }

    /** Trusted only for notifications delivered by the official Blu app package. */
    static Parsed parse(String raw, boolean trustedBluNotification) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String s = normalize(raw);
        if (OTP.matcher(s).find()) return null;
        Matcher bank = BANK.matcher(s);
        boolean knownBank = bank.find();
        // SMS must identify a known bank in its own text. Only Blu's exact app package may bypass this.
        if (!knownBank && !trustedBluNotification) return null;
        String lower = s.toLowerCase(Locale.ROOT);
        int outAt = first(lower, "برداشت", "خرید", "پرداخت", "کسر", "بدهکار", "پرید", "withdraw", "debit", "purchase");
        int inAt = first(lower, "واریز", "دریافت", "بستانکار", "افزایش موجودی", "نشست", "deposit", "credited", "credit");
        String type = null;
        if (outAt >= 0 && (inAt < 0 || outAt < inAt)) type = "expense";
        else if (inAt >= 0) type = "income";
        else if (lower.contains("انتقال")) {
            if (Pattern.compile("انتقال[^\\n]{0,24}به\\s*(?:حساب|کارت)?\\s*شما").matcher(lower).find()
                    || Pattern.compile("انتقال[^\\n]{0,20}از\\s*(?:حساب|کارت)").matcher(lower).find()) {
                type = "income";
            } else if (Pattern.compile("انتقال[^\\n]{0,24}(?:به|برای)\\s*(?:حساب|کارت)?").matcher(lower).find()) {
                type = "expense";
            }
        }
        String work = s.replaceAll("(?im)(?:مانده|موجودی|باقی\\s*مانده)[^\\n]*", " ")
                .replaceAll("(?i)(?:حساب|کارت|شماره|شبا|پیگیری|رهگیری|مرجع)\\s*[:：]?\\s*(?:\\*{2,}|x{2,})?[0-9*Xx-]{4,}", " ")
                .replaceAll("(?<![\\d])\\d{11,}(?![\\d])", " ")
                .replaceAll("(?<![\\d])\\d{2,4}[-/.]\\d{1,2}[-/.]\\d{1,4}(?![\\d])", " ")
                .replaceAll("(?<![\\d])\\d{1,2}:\\d{2}(?![\\d])", " ");

        Matcher m = AMOUNT_AFTER_KEYWORD.matcher(work);
        String amountText = null;
        String unit = null;
        String amountSign = null;
        if (m.find()) {
            amountText = m.group(1);
            amountSign = m.group(2);
            unit = m.group(3);
        }
        if (amountText == null) {
            Matcher blue = BLUE_AMOUNT.matcher(work);
            if (blue.find()) {
                amountText = blue.group(1);
                amountSign = blue.group(2);
                unit = blue.group(3);
            }
        }
        if (amountText == null) {
            Matcher fallback = AMOUNT_WITH_UNIT.matcher(work);
            if (!fallback.find()) return null;
            amountText = fallback.group(1);
            amountSign = fallback.group(2);
            unit = fallback.group(3);
            if (fallback.find()) return null; // more than one plausible amount: ask the user to enter it manually
        }
        // Internal amounts are stored in Rial. When a bank omits the unit, treat the figure as Rial.
        if (unit == null) unit = "ریال";
        if (type == null) {
            String signed = amountText.trim();
            if (signed.startsWith("+")) type = "income";
            else if (signed.startsWith("-") || "-".equals(amountSign)) type = "expense";
            else if ("+".equals(amountSign)) type = "income";
        }
        if (type == null) return null;
        String digits = amountText.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        long amount;
        try { amount = Long.parseLong(digits); }
        catch (NumberFormatException ex) { return null; }
        if (amount <= 0 || amount > 9_000_000_000_000L) return null;
        if ("تومان".equals(unit) || "irt".equalsIgnoreCase(unit) || "toman".equalsIgnoreCase(unit)
                || "tomans".equalsIgnoreCase(unit)) {
            if (amount > Long.MAX_VALUE / 10) return null;
            amount *= 10L;
        }
        String bankName = knownBank ? bank.group(1).replaceAll("\\s+", " ").trim()
                : (trustedBluNotification ? "بلو" : "");
        Matcher account = ACCOUNT.matcher(s);
        String accountNumber = account.find() ? account.group(1) : "";
        String bankKey = accountNumber.isEmpty() ? "" : digest("bank-account|" + accountNumber);
        String accountLast4 = accountNumber.length() >= 4 ? accountNumber.substring(accountNumber.length() - 4) : "";
        return new Parsed(type, amount, bankName, bankKey, accountLast4);
    }

    static void saveDraft(Context context, Parsed parsed, String source, long when, String fingerprint) {
        if (context == null || parsed == null) return;
        String id = digest((source == null ? "" : source) + "|" + parsed.type + "|" + parsed.amountRial + "|" +
                when + "|" + normalize(fingerprint == null ? "" : fingerprint));
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(when));
        synchronized (BankSmsParser.class) {
            SharedPreferences prefs = context.getSharedPreferences("tally_bank_drafts", Context.MODE_PRIVATE);
            JSONArray old;
            try { old = new JSONArray(prefs.getString("pending", "[]")); }
            catch (JSONException ex) { old = new JSONArray(); }
            for (int i = 0; i < old.length(); i++) {
                JSONObject item = old.optJSONObject(i);
                if (item != null && id.equals(item.optString("id"))) return;
            }
            JSONArray processed;
            try { processed = new JSONArray(prefs.getString("processed", "[]")); }
            catch (JSONException ex) { processed = new JSONArray(); }
            for (int i = 0; i < processed.length(); i++) {
                if (id.equals(processed.optString(i))) return;
            }
            JSONArray next = new JSONArray();
            try {
                JSONObject draft = new JSONObject().put("id", id).put("type", parsed.type)
                        .put("amountRial", parsed.amountRial).put("date", day)
                        .put("source", source == null || source.isEmpty()
                                ? (parsed.bank.isEmpty() ? "بانک" : "بانک " + parsed.bank) : source)
                        .put("when", when).put("currency", "IRR").put("bankKey", parsed.bankKey).put("bank", parsed.bank).put("bankAccountLast4", parsed.bankAccountLast4);
                next.put(draft);
                for (int i = 0; i < old.length() && next.length() < 50; i++) {
                    JSONObject item = old.optJSONObject(i);
                    if (item != null) next.put(item);
                }
                prefs.edit().putString("pending", next.toString()).apply();
            } catch (JSONException ignored) { }
        }
    }

    private static int first(String s, String... words) {
        int best = -1;
        for (String word : words) {
            int at = s.indexOf(word);
            if (at >= 0 && (best < 0 || at < best)) best = at;
        }
        return best;
    }

    static String normalize(String s) {
        return s.replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4')
                .replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9')
                .replace('٠','0').replace('١','1').replace('٢','2').replace('٣','3').replace('٤','4')
                .replace('٥','5').replace('٦','6').replace('٧','7').replace('٨','8').replace('٩','9')
                .replace('ي','ی').replace('ك','ک').replace('٬', ',').replace('،', ',')
                .replace('٫', '.').replace('−', '-').replace('–', '-')
                .replace('\u200c', ' ').replace('\u200f', ' ').replace('\u200e', ' ').trim();
    }

    private static String digest(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 16; i++) out.append(String.format(Locale.US, "%02x", bytes[i]));
            return out.toString();
        } catch (Exception ex) { return Integer.toHexString(value.hashCode()); }
    }
}
