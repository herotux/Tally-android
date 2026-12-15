package app.tally.expenses;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Receives only new SMS broadcasts; does not query or read the device's existing SMS inbox. */
public final class BankSmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] messages;
        try { messages = Telephony.Sms.Intents.getMessagesFromIntent(intent); }
        catch (RuntimeException ex) { return; }
        if (messages == null || messages.length == 0) return;
        StringBuilder body = new StringBuilder();
        String sender = "";
        long when = 0;
        for (SmsMessage message : messages) {
            if (message == null) continue;
            if (sender.isEmpty() && message.getOriginatingAddress() != null) sender = message.getOriginatingAddress();
            if (message.getMessageBody() != null) body.append(message.getMessageBody()).append('\n');
            if (message.getTimestampMillis() > when) when = message.getTimestampMillis();
        }
        if (body.length() == 0) return;
        String raw = body.toString().trim();
        BankSmsParser.Parsed parsed = BankSmsParser.parse(raw);
        if (parsed == null) return;
        String source = parsed.bank.isEmpty() ? (sender.isEmpty() ? "بانک" : sender) : "بانک " + parsed.bank;
        if (when <= 0) when = System.currentTimeMillis();
        BankSmsParser.saveDraft(context, parsed, source, when, "sms|" + sender + "|" + raw);
    }
}
